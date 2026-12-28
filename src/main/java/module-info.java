module lancall {
    requires javafx.controls;
    requires javafx.web;
    requires java.desktop;
    requires jdk.jsobject;
    requires java.prefs;
    requires java.logging;
    requires concentus;
    exports lancall;
    opens lancall to javafx.base, javafx.web;
}

