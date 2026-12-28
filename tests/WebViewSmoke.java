import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.scene.Scene;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import netscape.javascript.JSObject;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Runs in the actual JavaFX WebView, with a Java bridge double and no network traffic. */
public class WebViewSmoke extends Application {
    private final Bridge bridge = new Bridge();
    private javafx.scene.web.WebEngine engine;
    private static volatile boolean passed;
    public static void main(String[] args) {
        Thread timeout=new Thread(()->{try{TimeUnit.SECONDS.sleep(30);}catch(InterruptedException ignored){} if(!passed)System.exit(2);});
        timeout.setDaemon(true);timeout.start();
        launch(args);
        if(!passed)System.exit(1);
    }
    public static final class Bridge {
        String selected="", text="", conversation="", id="";
        boolean calling, muted, ptt;
        double volume=1;
        public void selectUser(String id){selected=id;}
        public double peerVolume(String id){return volume;}
        public void setPeerVolume(String id,double v){volume=v;}
        public void sendChat(String text,String conversation,String id){this.text=text;this.conversation=conversation;this.id=id;}
        public void toggleCall(boolean active){calling=active;}
        public void setMuted(boolean value){muted=value;}
        public void setPushToTalk(boolean value){ptt=value;}
        public String audioDevices(boolean input){return input?"MIC":"SPK";}
        public String micDevice(){return "MIC";}
        public String speakerDevice(){return "SPK";}
    }
    @Override public void start(Stage stage) {
        WebView view=new WebView();engine=view.getEngine();engine.setOnError(e->System.err.println(e.getMessage()));
        stage.setScene(new Scene(view,950,620));stage.show();
        engine.getLoadWorker().stateProperty().addListener((o,old,state)->{
            if(state==Worker.State.FAILED){Platform.exit();return;}
            if(state==Worker.State.SUCCEEDED)Platform.runLater(()->{
                try{test();passed=true;System.out.println("JavaFX WebView UI/Java bridge smoke passed");}
                catch(Throwable e){e.printStackTrace();}
                finally{Platform.exit();}
            });
        });
        engine.load(Path.of("src/main/resources/lan_call_minimal_desktop_ui.html").toAbsolutePath().toUri().toString());
    }
    private void run(String script){engine.executeScript(script);}
    private void require(String script){Object answer=engine.executeScript(script);if(!Boolean.TRUE.equals(answer))throw new AssertionError(script+" -> "+answer);}
    private void test(){
        JSObject window=(JSObject)engine.executeScript("window");
        window.setMember("lanCallBridge",bridge);
        run("localStorage.clear()");
        window.call("initializeLanCallLive","Test-PC",true,false,.025,"192.168.1.1");
        JSObject peers=(JSObject)engine.executeScript("[]");
        JSObject a=(JSObject)engine.executeScript("({})");
        a.setMember("id","a");a.setMember("name","Werkstatt");a.setMember("online",true);a.setMember("address","192.168.1.2");peers.setSlot(0,a);
        window.call("renderLanCallUsers",peers);
        run("document.querySelector('[data-peer-id=a]').click()");
        if(!bridge.selected.equals("a"))throw new AssertionError("Java bridge selection");
        require("document.getElementById('targetName').textContent==='Werkstatt'");
        run("document.getElementById('chatInput').value='Hallo'; document.getElementById('chatInput').dispatchEvent(new Event('input')); document.getElementById('send').click()");
        if(!bridge.text.equals("Hallo")||!bridge.conversation.equals("a"))throw new AssertionError("Java bridge chat");
        window.call("chatEvent","a",bridge.id,"","","delivered");
        require("document.getElementById('chatLog').textContent.indexOf('Zugestellt')>=0");
        run("document.getElementById('voiceTab').click(); document.getElementById('voiceCall').click()");
        if(!bridge.calling)throw new AssertionError("Java bridge call");
        require("document.getElementById('voiceState').textContent==='Wird gestartet'");
        window.call("callChanged",true);
        require("document.getElementById('voiceState').textContent==='Übertragung aktiv'");
        run("document.getElementById('stopCall').click()");
        if(bridge.calling)throw new AssertionError("Java bridge stop");
        window.call("callChanged",false);
        run("document.getElementById('mic').click()");
        if(!bridge.muted)throw new AssertionError("Java bridge mute");
        run("document.getElementById('settings').click()");
        require("document.getElementById('micDevice').value==='MIC' && document.getElementById('speakerDevice').value==='SPK'");
        run("document.getElementById('doneSettings').click()");
        require("document.getElementById('settingsOverlay').hidden");
        require("document.querySelector('.shell').getBoundingClientRect().width>700");
    }
}
