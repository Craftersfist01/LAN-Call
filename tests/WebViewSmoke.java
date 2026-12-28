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
public class WebViewSmoke {
    public static void main(String[] args) {
        Thread timeout=new Thread(()->{try{TimeUnit.SECONDS.sleep(30);}catch(InterruptedException ignored){} if(!SmokeApp.passed)System.exit(2);});
        timeout.setDaemon(true);timeout.start();
        Application.launch(SmokeApp.class,args);
        if(!SmokeApp.passed)System.exit(1);
    }
    public static class SmokeApp extends Application {
    private final Bridge bridge = new Bridge();
    private javafx.scene.web.WebEngine engine;
    private WebView view;
    private static volatile boolean passed;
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
        view=new WebView();engine=view.getEngine();engine.setOnError(e->System.err.println(e.getMessage()));
        stage.setScene(new Scene(new javafx.scene.Group(view),950,620));stage.show();view.setManaged(false);view.resize(932,547);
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
    private void screenshot(String name) throws Exception {
        // The DOM changes before WebKit has repainted its backing texture.
        waitForPaint(250);
        javafx.scene.image.WritableImage image=view.snapshot(null,null);
        java.awt.image.BufferedImage output=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.getPixelReader().getPixels(0,0,(int)image.getWidth(),(int)image.getHeight(),javafx.scene.image.PixelFormat.getIntArgbInstance(),((java.awt.image.DataBufferInt)output.getRaster().getDataBuffer()).getData(),0,(int)image.getWidth());
        java.nio.file.Files.createDirectories(Path.of("build/ui-preview"));
        javax.imageio.ImageIO.write(output,"png",Path.of("build/ui-preview",name+".png").toFile());
    }
    private void waitForPaint(int milliseconds) {
        Object key=new Object();
        var delay=new javafx.animation.PauseTransition(javafx.util.Duration.millis(milliseconds));
        delay.setOnFinished(event->Platform.exitNestedEventLoop(key,null));
        delay.play();
        Platform.enterNestedEventLoop(key);
    }
    // WebKit adopts the new bounds on a later JavaFX pulse.
    private void resizeView(int width, int height) {
        view.resize(width,height);
        String matches="innerWidth==="+width+" && innerHeight==="+height;
        for(int i=0;i<30 && !Boolean.TRUE.equals(engine.executeScript(matches));i++){
            waitForPaint(50);
        }
        System.out.println("WebView size "+engine.executeScript("innerWidth+' x '+innerHeight"));
        require(matches);
    }
    private void test() throws Exception {
        resizeView(932,547);
        JSObject window=(JSObject)engine.executeScript("window");
        window.setMember("lanCallBridge",bridge);
        run("localStorage.clear()");
        window.call("initializeLanCallLive","Test-PC",true,false,.025,"192.168.1.1");
        JSObject peers=(JSObject)engine.executeScript("[]");
        window.call("renderLanCallUsers",peers);
        require("document.querySelectorAll('.hardware svg, .tabs svg, #settings svg, #refresh svg, #send svg').length===9");
        require("document.querySelector('#mic').getAttribute('aria-pressed')==='true'");
        require("document.querySelector('#volume').disabled && document.querySelector('#send').disabled");
        require("document.querySelector('.brand').getBoundingClientRect().height<=40");
        screenshot("broadcast");
        resizeView(744,482);
        require("document.querySelector('.control-body').scrollWidth<=document.querySelector('.control-body').clientWidth");
        require("document.querySelector('#chatLog').clientHeight>=90");
        screenshot("compact");
        JSObject a=(JSObject)engine.executeScript("({})");
        a.setMember("id","a");a.setMember("name","Werkstatt");a.setMember("online",true);a.setMember("address","192.168.1.2");peers.setSlot(0,a);
        window.call("renderLanCallUsers",peers);
        run("document.querySelector('[data-peer-id=a]').click()");
        if(!bridge.selected.equals("a"))throw new AssertionError("Java bridge selection");
        require("document.getElementById('targetName').textContent==='Werkstatt'");
        require("document.querySelector('#volumeValue').getBoundingClientRect().bottom<=document.querySelector('#volume').getBoundingClientRect().top");
        require("document.querySelector('#dial').getBoundingClientRect().right<=document.querySelector('#volume').getBoundingClientRect().left");
        resizeView(950,620);
        run("document.getElementById('chatInput').value='Hallo'; document.getElementById('chatInput').dispatchEvent(new Event('input')); document.getElementById('send').click()");
        if(!bridge.text.equals("Hallo")||!bridge.conversation.equals("a"))throw new AssertionError("Java bridge chat");
        window.call("chatEvent","a",bridge.id,"","","delivered");
        require("document.getElementById('chatLog').textContent.indexOf('Zugestellt')>=0");
        screenshot("chat");
        run("document.getElementById('voiceTab').click(); document.getElementById('voiceCall').click()");
        if(!bridge.calling)throw new AssertionError("Java bridge call");
        require("document.getElementById('voiceState').textContent==='Wird gestartet'");
        window.call("callChanged",true);
        require("document.getElementById('voiceState').textContent==='Übertragung aktiv'");
        screenshot("voice");
        run("document.getElementById('stopCall').click()");
        if(bridge.calling)throw new AssertionError("Java bridge stop");
        window.call("callChanged",false);
        run("document.getElementById('mic').click()");
        require("document.querySelector('#mic').getAttribute('aria-pressed')==='false' && getComputedStyle(document.querySelector('#mic .slash')).display!=='none'");
        if(!bridge.muted)throw new AssertionError("Java bridge mute");
        run("document.getElementById('settings').click()");
        require("document.getElementById('micDevice').value==='MIC' && document.getElementById('speakerDevice').value==='SPK'");
        run("document.getElementById('doneSettings').click()");
        require("document.getElementById('settingsOverlay').hidden");
        require("document.querySelector('.shell').getBoundingClientRect().width>700");
    }
}
}
