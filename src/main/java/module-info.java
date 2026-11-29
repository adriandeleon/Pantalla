module pantalla {
    requires javafx.controls;
    requires atlantafx.base;
    // Material Design icons. The pack is a service provider, required explicitly so jlink includes it.
    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.ikonli.material2;

    // Tray icon: the AWT backend (Windows, macOS) and Java2D for the icon image ...
    requires java.desktop;
    // ... and the Linux StatusNotifierItem backend over D-Bus. The transport and the
    // slf4j -> java.util.logging bridge are service providers, required explicitly so jlink
    // includes them.
    requires org.freedesktop.dbus;
    requires org.freedesktop.dbus.transport.jre;
    requires org.slf4j.jul;

    exports pantalla;
    exports pantalla.ddc;
    // dbus-java reflects over the exported StatusNotifierItem and menu objects and their structs.
    exports pantalla.tray to org.freedesktop.dbus;
    opens pantalla.tray to org.freedesktop.dbus;
}
