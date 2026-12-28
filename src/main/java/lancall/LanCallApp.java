package lancall;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import netscape.javascript.JSObject;

import java.io.*;
import java.net.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.awt.AWTException;
import java.awt.TrayIcon;
import java.awt.SystemTray;
import java.awt.PopupMenu;
import java.awt.MenuItem;
import java.awt.image.BufferedImage;

public final class LanCallApp extends Application {
    private static final int FOCUS_PORT = 49131;
    private static FileChannel instanceChannel;
    private static FileLock instanceLock;
    private static ServerSocket focusServer;

    private final NetworkEngine network = new NetworkEngine();
    private WebEngine engine;
    private Stage mainStage;
    private boolean uiReady;
    private String name = network.displayName();
    private final Bridge bridge = new Bridge(); // WebView bridge must be strongly reachable.
    private final java.util.concurrent.ExecutorService chatExecutor = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r,"chat-send"); t.setDaemon(true); return t; });
    private String selectedPeerId;
    private NetworkEngine.Peer newerPeer;
    private boolean backgroundMode;
    private TrayIcon trayIcon;

    @Override public void start(Stage stage) {
        if (!acquireSingleInstance()) { signalExistingInstance(); System.exit(0); }
        backgroundMode = getParameters().getRaw().contains("--background");
        startFocusListener(stage);
        mainStage = stage;
        stage.setTitle("LAN-Call");
        try (InputStream icon=getClass().getResourceAsStream("/lancall-icon.png")) {
            if(icon!=null)stage.getIcons().add(new javafx.scene.image.Image(icon));
        } catch(IOException e){java.util.logging.Logger.getLogger(LanCallApp.class.getName()).log(java.util.logging.Level.WARNING,"App-Icon konnte nicht geladen werden",e);}
        stage.setMinWidth(760); stage.setMinHeight(520);
        stage.setWidth(950); stage.setHeight(620); stage.setResizable(true);

        WebView view = new WebView();
        view.setContextMenuEnabled(false);
        engine = view.getEngine();
        engine.getLoadWorker().stateProperty().addListener((obs, old, state) -> {
            if (state == Worker.State.SUCCEEDED) {
                JSObject window = (JSObject) engine.executeScript("window");
                window.setMember("lanCallBridge", bridge);
                uiReady = true;
                window.call("initializeLanCallLive", name, network.isFilter(), network.isPushToTalk(), network.threshold(), NetworkEngine.localIp());
                network.setUiCallbacks(this::onChatEvent, active -> invoke("callChanged", active), () -> Platform.runLater(this::exitApplication));
                network.start(this::onPeers, this::onChatPayload, this::onSpeaking, this::setStatus, this::onTransfer);
            }
        });
        engine.load(Objects.requireNonNull(getClass().getResource("/lan_call_minimal_desktop_ui.html")).toExternalForm());

        stage.setScene(new Scene(view));
        setupTray(stage);
        if (backgroundMode) { stage.hide(); } else { stage.show(); ensureAutostart(); }
        stage.setOnCloseRequest(e -> {
            e.consume();
            if (backgroundMode) stage.hide();
            else exitApplication();
        });
    }

    public final class Bridge {
        public void refresh() { network.setDisplayName(name); }
        public void setName(String value) {
            name = value == null || value.trim().isEmpty() ? "Mein PC" : value.trim().replace("|","");
            network.setDisplayName(name);
        }
        public void selectUser(String id) { selectedPeerId = id == null || id.isEmpty() ? null : id; network.setCallTarget(selectedPeerId); }
        public void toggleCall(boolean active) { if (active != network.isCalling()) network.toggleCall(); else invoke("callChanged", network.isCalling()); }
        public void setMuted(boolean value) { network.setMuted(value); }
        public void setDeafened(boolean value) { network.setDeafened(value); }
        public void setFilter(boolean value) { network.setFilter(value); }
        public void setPeerVolume(String id, double value) { network.setPeerVolume(id, value); }
        public double peerVolume(String id) { return network.peerVolume(id); }
        public String audioDevices(boolean input) { return network.audioDevices(input); }
        public String micDevice() { return network.micDevice(); }
        public String speakerDevice() { return network.speakerDevice(); }
        public void setMicDevice(String value) { network.setMicDevice(value); }
        public void setSpeakerDevice(String value) { network.setSpeakerDevice(value); }
        public void setPushToTalk(boolean value) { network.setPushToTalk(value); }
        public void setPttPressed(boolean value) { network.setPttPressed(value); }
        public void setSpeechThreshold(double value) { network.setSpeechThreshold(value); }
        public void sendChat(String text, String conversation, String messageId) {
            String target = conversation.isEmpty() ? null : conversation;
            String sender = name;
            chatExecutor.execute(() -> network.sendChat(sender, text, target, messageId));
        }
        public void chooseAvatar() {
            javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
            chooser.setTitle("Profilbild auswählen");
            chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Bilder","*.png","*.jpg","*.jpeg","*.gif"));
            File file = chooser.showOpenDialog(mainStage);
            if(file == null)return;
            try {
                if(file.length()>2_000_000){setStatus("Profilbild darf höchstens 2 MB groß sein");return;}
                String extension=file.getName().toLowerCase(Locale.ROOT);
                String mime=extension.endsWith(".png")?"image/png":extension.endsWith(".gif")?"image/gif":"image/jpeg";
                invoke("avatarChanged","data:"+mime+";base64,"+Base64.getEncoder().encodeToString(Files.readAllBytes(file.toPath())));
            } catch(IOException e){setStatus("Profilbild konnte nicht gelesen werden");}
        }
        public void chooseFile() {
            if(selectedPeerId == null){setStatus("Bitte zuerst einen Online-Kontakt auswählen");return;}
            javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
            chooser.setTitle("Datei auswählen");
            File file=chooser.showOpenDialog(mainStage);
            if(file!=null){
                String target=selectedPeerId;
                String transferId=network.sendFile(file,target,name);
                if(transferId!=null) callJs("addLanCallTransfer",transferId,file.getName(),file.length(),target);
            }
        }
        public void cancelFile(String transferId) { network.cancelFile(transferId); }
        public void openFile(String path) {
            try { File file=new File(path);if(!file.isFile())throw new IOException("Datei fehlt");java.awt.Desktop.getDesktop().open(file); }
            catch(Exception e){setStatus("Datei nicht verfügbar oder konnte nicht geöffnet werden");}
        }
        public void update() {
            NetworkEngine.Peer peer=newerPeer;
            if(peer==null||!peer.online()){setStatus("Update-Quelle nicht verfügbar");return;}
            javafx.scene.control.Alert alert=new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION,
                "Update von "+peer.name()+" ("+peer.version()+") übernehmen? Die JAR wird ohne Signaturprüfung ersetzt. Nur einer vertrauenswürdigen Quelle zustimmen.",
                javafx.scene.control.ButtonType.OK,javafx.scene.control.ButtonType.CANCEL);
            alert.initOwner(mainStage);
            if(alert.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL)==javafx.scene.control.ButtonType.OK)network.updateFromPeer(peer);
        }
    }

    private void onPeers(Collection<NetworkEngine.Peer> peers) {
        List<NetworkEngine.Peer> snapshot=new ArrayList<>(peers);
        Platform.runLater(() -> {
            newerPeer=snapshot.stream().filter(p -> p.online()&&NetworkEngine.isNewer(p.version()))
                .max(Comparator.comparing(NetworkEngine.Peer::version,NetworkEngine::compareVersion)).orElse(null);
            JSObject array=(JSObject)engine.executeScript("[]");
            for(int i=0;i<snapshot.size();i++){
                NetworkEngine.Peer p=snapshot.get(i);
                JSObject row=(JSObject)engine.executeScript("({})");
                row.setMember("id",p.id());row.setMember("name",p.name());row.setMember("online",p.online());
                row.setMember("address",p.address().getHostAddress());array.setSlot(i,row);
            }
            callJs("renderLanCallUsers",array);
            callJs("showLanCallUpdate",newerPeer==null?"":newerPeer.version());
        });
    }
    private void onChatEvent(NetworkEngine.ChatEvent event){
        invoke("chatEvent",event.conversation(),event.messageId(),event.name(),event.text(),event.state());
        if(backgroundMode&&event.state().equals("received"))showTrayNotification(event.name(),event.text());
    }
    private void onChatPayload(String payload){
        if(payload.startsWith("FILE|")){String[] x=payload.split("\\|",3);if(x.length==3)invoke("addLanCallFileCard",x[1],x[2]);}
    }
    private void onSpeaking(String id){invoke("markLanCallSpeaking",id);}
    private void onTransfer(NetworkEngine.TransferProgress p){invoke("updateLanCallTransfer",p.id(),p.done(),p.total(),p.finished(),p.failed(),p.cancelled());}
    private void setStatus(String text){invoke("setStatus",text);}
    private void invoke(String method,Object... args){if(uiReady)Platform.runLater(()->callJs(method,args));}
    private void callJs(String method,Object... args){
        try{((JSObject)engine.executeScript("window")).call(method,args);}
        catch(Exception e){java.util.logging.Logger.getLogger(LanCallApp.class.getName()).log(java.util.logging.Level.WARNING,"UI callback "+method,e);}
    }

    private static boolean acquireSingleInstance() { try { Path d=Paths.get(System.getProperty("user.home"),".lancall"); Files.createDirectories(d); instanceChannel=FileChannel.open(d.resolve("LAN-Call-v1.0.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE); instanceLock=instanceChannel.tryLock(); return instanceLock!=null; } catch (OverlappingFileLockException|IOException e) { return false; } }
    private static void releaseSingleInstance() { try { if(instanceLock!=null)instanceLock.release(); } catch(IOException ignored){} try{if(instanceChannel!=null)instanceChannel.close();}catch(IOException ignored){} }
    private static void signalExistingInstance() { try(Socket s=new Socket(InetAddress.getLoopbackAddress(),FOCUS_PORT); Writer w=new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8)){w.write("FOCUS\n");w.flush();}catch(IOException ignored){} }
    private static void startFocusListener(Stage stage) { try { focusServer=new ServerSocket(FOCUS_PORT,10,InetAddress.getLoopbackAddress()); Thread t=new Thread(()->{while(!focusServer.isClosed())try(Socket s=focusServer.accept();BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8))){if("FOCUS".equals(r.readLine()))Platform.runLater(()->{stage.setIconified(false);stage.show();stage.toFront();stage.requestFocus();});}catch(IOException ignored){break;}},"focus-listener");t.setDaemon(true);t.start();}catch(IOException ignored){} }
    private static void stopFocusListener(){try{if(focusServer!=null)focusServer.close();}catch(IOException ignored){}}

    private void showTrayNotification(String title, String message) { if (trayIcon != null) trayIcon.displayMessage("LAN-Call – " + title, message, TrayIcon.MessageType.INFO); }

    private void exitApplication() {
        chatExecutor.shutdownNow();
        network.close();
        stopFocusListener();
        releaseSingleInstance();
        if (trayIcon != null && SystemTray.isSupported()) SystemTray.getSystemTray().remove(trayIcon);
        Platform.exit();
        System.exit(0);
    }

    private void setupTray(Stage stage) {
        if (!SystemTray.isSupported()) return;
        PopupMenu menu = new PopupMenu();
        MenuItem open = new MenuItem("LAN-Call öffnen");
        MenuItem exit = new MenuItem("LAN-Call beenden");
        open.addActionListener(e -> Platform.runLater(() -> { stage.show(); stage.toFront(); stage.requestFocus(); }));
        exit.addActionListener(e -> Platform.runLater(() -> { network.close(); stopFocusListener(); releaseSingleInstance(); if (trayIcon != null) SystemTray.getSystemTray().remove(trayIcon); Platform.exit(); System.exit(0); }));
        menu.add(open); menu.addSeparator(); menu.add(exit);
        BufferedImage image;
        try (InputStream icon=getClass().getResourceAsStream("/lancall-icon.png")) {
            if(icon==null)return;
            image=javax.imageio.ImageIO.read(icon);
            if(image==null)return;
        } catch(IOException e){return;}
        trayIcon = new TrayIcon(image, "LAN-Call", menu); trayIcon.setImageAutoSize(true);
        try { SystemTray.getSystemTray().add(trayIcon); } catch (AWTException ignored) { }
    }

    private void ensureAutostart() {
        try {
            Path location = Paths.get(LanCallApp.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path root = location.getParent().getParent();
            Path exe = root.resolve(root.getFileName().toString() + ".exe");
            String command = "\"" + exe + "\" --background";
            new ProcessBuilder("reg", "add", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run", "/v", "LAN-Call", "/t", "REG_SZ", "/d", command, "/f").start();
        } catch (Exception ignored) { }
    }
}

