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
    private String name = System.getProperty("user.name", "Mein PC");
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
        stage.setMinWidth(760); stage.setMinHeight(520);
        stage.setWidth(950); stage.setHeight(620); stage.setResizable(true);

        WebView view = new WebView();
        view.setContextMenuEnabled(false);
        engine = view.getEngine();
        engine.getLoadWorker().stateProperty().addListener((obs, old, state) -> {
            if (state == Worker.State.SUCCEEDED) {
                JSObject window = (JSObject) engine.executeScript("window");
                window.setMember("lanCallBridge", new Bridge());
                uiReady = true;
                engine.executeScript("window.initializeLanCallLive('" + js(name) + "')");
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

    private final class Bridge {
        public void refresh() { network.broadcastPresence(name); }
        public void setName(String value) { name = value == null || value.trim().isEmpty() ? "Mein PC" : value.trim(); network.broadcastPresence(name); }
        public void selectUser(String id) { selectedPeerId = id; network.setCallTarget(id); }
        public void toggleCall(boolean active) { if (active != network.isCalling()) network.toggleCall(); }
        public void setMuted(boolean value) { network.setMuted(value); }
        public void setDeafened(boolean value) { network.setDeafened(value); }
        public void setFilter(boolean value) { network.setFilter(value); }
        public void setPeerVolume(String id, double value) { network.setPeerVolume(id, value); }
        public String audioDevices() { return network.audioDevices(); }
        public void setMicDevice(String value) { network.setMicDevice(value); }
        public void setSpeakerDevice(String value) { network.setSpeakerDevice(value); }
        public void setPushToTalk(boolean value) { network.setPushToTalk(value); }
        public void setPttPressed(boolean value) { network.setPttPressed(value); }
        public void setSpeechThreshold(double value) { network.setSpeechThreshold(value); }
        public void sendChat(String text) { network.sendChat(name, text, selectedPeerId); }
        public void chooseFile() {
            if (selectedPeerId == null) { setStatus("Bitte zuerst einen LAN-Nutzer auswählen"); return; }
            // Native Windows file picker, instead of a WebView/JavaFX chooser.
            java.awt.FileDialog chooser = new java.awt.FileDialog((java.awt.Frame) null, "Datei oder Medium auswählen", java.awt.FileDialog.LOAD);
            chooser.setMultipleMode(false);
            chooser.setVisible(true);
            if (chooser.getFile() != null && chooser.getDirectory() != null) {
                File file = new File(chooser.getDirectory(), chooser.getFile());
                String transferId = network.sendFile(file, selectedPeerId, name);
                if (transferId != null) runJs("window.addLanCallTransfer('" + js(transferId) + "','" + js(file.getName()) + "'," + file.length() + ")");
            }
        }
        public void cancelFile(String transferId) { network.cancelFile(transferId); }
        public void sendFileBase64(String fileName, String dataUrl) {
            if (selectedPeerId == null) { setStatus("Bitte zuerst einen LAN-Nutzer auswählen"); return; }
            try {
                int comma = dataUrl.indexOf(',');
                String encoded = comma >= 0 ? dataUrl.substring(comma + 1) : dataUrl;
                network.sendFileBytes(fileName, Base64.getDecoder().decode(encoded), selectedPeerId);
                runJs("window.addLanCallFileCard('" + js(fileName) + "','Gesendet')");
            } catch (Exception e) { setStatus("Datei konnte nicht gelesen werden"); }
        }
        public void openFile(String path) { try { java.awt.Desktop.getDesktop().open(new File(path)); } catch (Exception e) { setStatus("Datei konnte nicht geöffnet werden"); } }
        public void update() { if (newerPeer != null) network.updateFromPeer(newerPeer); }
    }

    private void onPeers(Collection<NetworkEngine.Peer> peers) {
        Platform.runLater(() -> {
            newerPeer = peers.stream().filter(p -> NetworkEngine.isNewer(p.version()))
                    .max(Comparator.comparing(NetworkEngine.Peer::version, NetworkEngine::compareVersion)).orElse(null);
            String json = peers.stream().map(p -> "{\"id\":\"" + js(p.id()) + "\",\"name\":\"" + js(p.name()) + "\",\"initials\":\"" + js(initials(p.name())) + "\",\"online\":" + p.online() + "}").reduce((a,b) -> a + "," + b).orElse("");
            runJs("window.renderLanCallUsers([" + json + "])" );
            if (newerPeer != null) runJs("window.showLanCallUpdate()" );
            setStatus(peers.isEmpty() ? "Bereit" : peers.size() + " LAN-Nutzer gefunden");
        });
    }

    private void onChatPayload(String payload) { if(payload.startsWith("FILE|")){String[] x=payload.split("\\|",3);if(x.length==3)runJs("window.addLanCallFileCard('"+js(x[1])+"','"+js(x[2])+"')");return;} int i = payload.indexOf('|'); if (i >= 0) { String who=payload.substring(0,i), text=payload.substring(i+1); runJs("window.addLanCallMessage('" + js(who) + "','" + js(text) + "')"); if(backgroundMode) showTrayNotification(who, text); } }
    private void onSpeaking(String id) { runJs("window.markLanCallSpeaking('" + js(id) + "')"); }
    private void onTransfer(NetworkEngine.TransferProgress progress) {
        runJs("window.updateLanCallTransfer('" + js(progress.id()) + "'," + progress.done() + "," + progress.total() + "," + progress.finished() + "," + progress.failed() + "," + progress.cancelled() + ")");
    }
    private void setStatus(String text) { runJs("setStatus('" + js(text) + "')"); }
    private void runJs(String script) { if (uiReady) Platform.runLater(() -> { try { engine.executeScript(script); } catch (Exception ignored) { } }); }
    private static String js(String value) { return value.replace("\\", "\\\\").replace("'", "\\'").replace("\r", " ").replace("\n", "\\n"); }
    private static String initials(String value) { String[] p=value.trim().split("\\s+"); return p.length>1 ? (p[0].substring(0,1)+p[1].substring(0,1)).toUpperCase() : value.substring(0,Math.min(2,value.length())).toUpperCase(); }

    private static boolean acquireSingleInstance() { try { Path d=Paths.get(System.getProperty("user.home"),".lancall"); Files.createDirectories(d); instanceChannel=FileChannel.open(d.resolve("LAN-Call-v1.0.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE); instanceLock=instanceChannel.tryLock(); return instanceLock!=null; } catch (OverlappingFileLockException|IOException e) { return false; } }
    private static void releaseSingleInstance() { try { if(instanceLock!=null)instanceLock.release(); } catch(IOException ignored){} try{if(instanceChannel!=null)instanceChannel.close();}catch(IOException ignored){} }
    private static void signalExistingInstance() { try(Socket s=new Socket(InetAddress.getLoopbackAddress(),FOCUS_PORT); Writer w=new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8)){w.write("FOCUS\n");w.flush();}catch(IOException ignored){} }
    private static void startFocusListener(Stage stage) { try { focusServer=new ServerSocket(FOCUS_PORT,10,InetAddress.getLoopbackAddress()); Thread t=new Thread(()->{while(!focusServer.isClosed())try(Socket s=focusServer.accept();BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8))){if("FOCUS".equals(r.readLine()))Platform.runLater(()->{stage.setIconified(false);stage.show();stage.toFront();stage.requestFocus();});}catch(IOException ignored){break;}},"focus-listener");t.setDaemon(true);t.start();}catch(IOException ignored){} }
    private static void stopFocusListener(){try{if(focusServer!=null)focusServer.close();}catch(IOException ignored){}}

    private void showTrayNotification(String title, String message) { if (trayIcon != null) trayIcon.displayMessage("LAN-Call – " + title, message, TrayIcon.MessageType.INFO); }

    private void exitApplication() {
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
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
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

