package pantalla;

import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import atlantafx.base.controls.Spacer;
import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import atlantafx.base.theme.Styles;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;
import org.kordamp.ikonli.material2.Material2MZ;
import pantalla.ddc.DdcException;
import pantalla.ddc.DdcMonitor;
import pantalla.ddc.DdcPacket;
import pantalla.ddc.DdcPlatform;
import pantalla.ddc.Vcp;
import pantalla.ddc.VcpReply;

public final class App extends Application {

    /** How often to ask the monitor whether its buttons changed anything. */
    private static final Duration POLL_INTERVAL = Duration.seconds(3);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private DdcPlatform platform;
    private final DdcWorker worker = new DdcWorker(this::showError);
    private final Profiles profiles = new Profiles();
    private final List<DdcMonitor> monitors = new ArrayList<>();
    private final List<Feature> features = new ArrayList<>();
    private final List<Slider> sliders = new ArrayList<>();

    private final ComboBox<DdcMonitor> monitorBox = new ComboBox<>();
    private final Label statusLabel = new Label();
    private final Button refreshButton = new Button("Refresh");
    private final ListView<String> profileList = new ListView<>();
    private final History history = new History();
    private final Settings settings = new Settings();
    private pantalla.tray.PantallaTray tray;
    /** Bumped on every tray start/stop, so an init that finishes late can tell it's stale. */
    private int trayGeneration;
    private pantalla.tray.TrayMenu lastTrayMenu;
    private String lastTrayTooltip;
    private boolean quitting;
    private final Label trayStatus = hint("");
    {
        // take no space while there's nothing to say
        trayStatus.managedProperty().bind(trayStatus.textProperty().isNotEmpty());
        trayStatus.visibleProperty().bind(trayStatus.textProperty().isNotEmpty());
    }
    private final ListView<History.Snapshot> historyList = new ListView<>();
    /** The snapshot taken when each monitor was first read in this run, by monitor name. */
    private final Map<String, History.Snapshot> sessionStart = new java.util.HashMap<>();
    private final Label brightnessLocked = hint(
            "Aim Stabilizer is on. It strobes the backlight, and the monitor may ignore brightness "
                    + "changes until it's turned off on the Gaming page.");
    private final Label infoModel = infoValue();
    private final Label infoConnection = infoValue();
    private StackPane pages;
    private Stage stage;
    private boolean dark;
    private int kelvinPerStep = 100;
    /** Last known brightness and picture mode, for the tray menu (-1 = unknown). */
    private int trayBrightness = -1;
    private int trayPictureMode = -1;
    private boolean pollSupported = true;
    /**
     * Two-byte manufacturer codes the selected monitor has answered, and ones it hasn't.
     * Vendor codes are only ever written to a monitor that answered them (a profile saved on
     * one monitor may be applied to another), and unanswered ones aren't asked again.
     */
    private final java.util.Set<Integer> vendorAnswered = new java.util.HashSet<>();
    private final java.util.Set<Integer> vendorMissing = new java.util.HashSet<>();
    /** When the last poll ran; only touched on the DDC thread. */
    private long lastPollNanos;

    public static void main(String[] args) {
        if (java.util.Arrays.asList(args).contains(WAKE_ARG)) {
            System.exit(wakeFromCommandLine());
        }
        // One Pantalla per config folder: two would fight over the monitor's DDC/CI bus. A second
        // launch asks the running one to show its window, and exits.
        try {
            var outcome = pantalla.os.SingleInstance.claim(Profiles.configDir(), List.of(), java.nio.file.Path.of("").toAbsolutePath());
            if (outcome instanceof pantalla.os.SingleInstance.Outcome.HandedOff) {
                System.exit(0);
            }
            instance = ((pantalla.os.SingleInstance.Outcome.Primary) outcome).instance();
        } catch (IOException e) {
            System.err.println("pantalla: couldn't check for a running copy (" + e.getMessage() + "); starting anyway");
        }
        launch(args);
    }

    /** This process's claim on the config folder; null if it couldn't be made. */
    private static pantalla.os.SingleInstance instance;

    /** {@code pantalla --wake}: bring the picture back without opening a window (for a keyboard shortcut). */
    static final String WAKE_ARG = "--wake";

    private static int wakeFromCommandLine() {
        return Wake.run();
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        dark = Platform.getPreferences().getColorScheme() == ColorScheme.DARK;
        applyTheme();

        brightnessLocked.getStyleClass().setAll("label", Styles.TEXT_SMALL, Styles.WARNING);
        showBrightnessLock(false);

        Map<String, Node> pageMap = new LinkedHashMap<>();
        pageMap.put("Picture", page(
                card("Picture",
                        level("Brightness", Vcp.BRIGHTNESS),
                        brightnessLocked,
                        level("Contrast", Vcp.CONTRAST),
                        level("Sharpness", Vcp.SHARPNESS))));
        pageMap.put("Gaming", page(
                vendorCard("Picture mode", GIGABYTE,
                        choice("Mode", Vcp.GB_PICTURE_MODE, Vcp.GB_PICTURE_MODES, false),
                        hint("Each picture mode keeps its own brightness, color and gaming settings.")),
                vendorCard("Gaming", GIGABYTE,
                        level("Black Equalizer", Vcp.GB_BLACK_EQUALIZER),
                        choice("Overdrive", Vcp.GB_OVERDRIVE, Vcp.GB_OVERDRIVE_LEVELS, false),
                        choice("Aim Stabilizer", Vcp.GB_AIM_STABILIZER, Vcp.OFF_ON, false),
                        choice("Super Resolution", Vcp.GB_SUPER_RESOLUTION, Vcp.GB_SUPER_RESOLUTION_LEVELS, false),
                        level("Low Blue Light", Vcp.GB_LOW_BLUE_LIGHT),
                        choice("Display mode", Vcp.DISPLAY_SCALING, Vcp.FI32U_DISPLAY_MODES, false),
                        hint("Other monitors show these greyed out.")),
                vendorCard("Game Assist", GIGABYTE,
                        choice("Crosshair", Vcp.GB_CROSSHAIR, Vcp.GB_CROSSHAIRS, false),
                        choice("Refresh rate", Vcp.GB_REFRESH_OVERLAY, Vcp.OFF_ON, false),
                        choice("Gaming timer", Vcp.GB_TIMER, Vcp.GB_TIMERS, false),
                        choice("Gaming counter", Vcp.GB_COUNTER, Vcp.OFF_ON, false),
                        hint("On-screen overlays: refresh rate, timer and counter show in a corner of the screen."))));
        List<Node> axes = new ArrayList<>();
        for (int i = 0; i < Vcp.GB_SIX_AXIS_NAMES.size(); i++) {
            String color = Vcp.GB_SIX_AXIS_NAMES.get(i);
            axes.add(level(color + " saturation", Vcp.GB_SIX_AXIS_FIRST + 2 * i, 100));
            axes.add(level(color + " hue", Vcp.GB_SIX_AXIS_FIRST + 2 * i + 1));
        }
        axes.add(hint("Hue and saturation for each of six colors, as in the monitor's 6 axis Color menu "
                + "(50 is neutral)."));
        pageMap.put("Color", page(
                vendorCard("Tone", GIGABYTE,
                        choice("Color temp.", Vcp.GB_COLOR_TEMP, Vcp.GB_COLOR_TEMPS, false),
                        level("User red", Vcp.GB_USER_RED),
                        level("User green", Vcp.GB_USER_GREEN),
                        level("User blue", Vcp.GB_USER_BLUE),
                        choice("Gamma", Vcp.GB_GAMMA, Vcp.GB_GAMMAS, false),
                        level("Color vibrance", Vcp.GB_COLOR_VIBRANCE),
                        choice("Advance contrast", Vcp.GB_ADVANCE_CONTRAST, Vcp.GB_ADVANCE_CONTRAST_LEVELS, false),
                        hint("Kept per picture mode. The user levels apply with the User Define "
                                + "color temperature.")),
                vendorCard("6 axis color", GIGABYTE, axes.toArray(Node[]::new)),
                card("Preset",
                        choice("Preset", Vcp.COLOR_PRESET, Vcp.COLOR_PRESETS, false),
                        colorTemperature(),
                        hint("The temperature follows the preset. This monitor ignores direct temperature changes.")),
                card("Gain",
                        level("Red", Vcp.RED_GAIN),
                        level("Green", Vcp.GREEN_GAIN),
                        level("Blue", Vcp.BLUE_GAIN),
                        hint("Gains usually apply only with the User preset.")),
                card("Black level",
                        level("Red", Vcp.RED_BLACK_LEVEL),
                        level("Green", Vcp.GREEN_BLACK_LEVEL),
                        level("Blue", Vcp.BLUE_BLACK_LEVEL),
                        hint("Raises or lowers the darkest shades of each color."))));
        pageMap.put("Input", page(
                card("Input",
                        choice("Source", Vcp.INPUT_SOURCE, Vcp.INPUTS, true),
                        hint("Switching away from this computer's input blanks this screen. The monitor only "
                                + "takes input changes from the computer it's showing, so switch back with its "
                                + "buttons or from the other computer.")),
                kvmCard(),
                sharedCard()));
        pageMap.put("Audio", page(
                card("Audio",
                        level("Volume", Vcp.VOLUME))));
        pageMap.put("Profiles", page(profilesCard()));
        pageMap.put("History", page(historyCard()));
        pageMap.put("System", page(infoCard(), trayCard(), startupCard(), resetCard(), card("Power", powerRow())));
        pageMap.put("About", page(aboutCard(), textCard("Credits", "NOTICE"), textCard("License", "LICENSE")));

        pages = new StackPane(pageMap.values().toArray(Node[]::new));
        pages.setDisable(true);

        BorderPane root = new BorderPane();
        root.setTop(header());
        root.setLeft(nav(pageMap));
        root.setCenter(pages);
        root.setBottom(statusBar());

        Scene scene = new Scene(root, 780, 620);
        scene.getStylesheets().add(App.class.getResource("app.css").toExternalForm());
        stage.setTitle("Pantalla");
        for (int size : new int[] {16, 32, 48, 64, 128, 256}) {
            var icon = App.class.getResourceAsStream("icon-" + size + ".png");
            if (icon != null) {
                stage.getIcons().add(new javafx.scene.image.Image(icon));
            }
        }
        stage.setScene(scene);
        stage.setMinWidth(640);
        stage.setMinHeight(420);
        stage.setOnCloseRequest(e -> {
            if (!quitting && closeHidesWindow()) {
                e.consume();
                stage.hide();
            }
        });
        // Started at login with --minimized: come up behind the tray icon (startTray shows the
        // window after all if no tray appears); without a tray setting, start minimized instead.
        boolean minimized = getParameters().getRaw().contains(pantalla.os.AutostartSpec.MINIMIZED);
        if (minimized && !settings.tray()) {
            stage.setIconified(true);
        }
        if (!minimized || !settings.tray()) {
            stage.show();
        }
        if (settings.tray()) {
            startTray();
        }
        refreshAutostart();
        if (instance != null) {
            // another launch of Pantalla: bring this window up instead
            instance.deliverTo(inputs -> Platform.runLater(() -> {
                showWindow();
                status("Pantalla is already running");
            }));
        }

        Timeline poll = new Timeline(new KeyFrame(POLL_INTERVAL, e -> pollForChanges()));
        poll.setCycleCount(Timeline.INDEFINITE);
        poll.play();

        try {
            platform = DdcPlatform.current();
            discover();
        } catch (RuntimeException e) {
            showError(e);
        }
    }

    @Override
    public void stop() {
        if (tray != null) {
            tray.dispose();
        }
        if (instance != null) {
            instance.close();
        }
        worker.shutdown(() -> monitors.forEach(DdcMonitor::close));
        // The D-Bus and AWT tray threads aren't daemons; don't let them keep the JVM alive.
        new Thread(() -> {
            try {
                Thread.sleep(500); // let the DDC thread close the monitors
            } catch (InterruptedException ignored) {
                // exit anyway
            }
            System.exit(0);
        }, "exit").start();
    }

    // ------------------------------------------------------------------- tray

    private boolean closeHidesWindow() {
        return tray != null && settings.closeToTray();
    }

    /** Creating a tray can block (D-Bus, AWT), so it happens on its own thread. */
    private void startTray() {
        int generation = ++trayGeneration;
        trayStatus.setText("Starting the tray icon…");
        Thread t = new Thread(() -> {
            var created = pantalla.tray.Trays.create(
                    () -> Platform.runLater(this::showWindow),
                    () -> Platform.runLater(this::quit),
                    id -> Platform.runLater(() -> onTrayAction(id)));
            Platform.runLater(() -> {
                if (generation != trayGeneration) {
                    created.ifPresent(pantalla.tray.PantallaTray::dispose); // turned off meanwhile
                    return;
                }
                tray = created.orElse(null);
                lastTrayMenu = null;
                lastTrayTooltip = null;
                if (tray == null && !stage.isShowing()) {
                    showWindow(); // started --minimized, but there's no tray to wait behind
                }
                trayStatus.setText(tray != null ? "" : "This desktop has no tray. On GNOME, install the "
                        + "AppIndicator extension; until then closing the window quits Pantalla.");
                updateImplicitExit();
                pushTray();
            });
        }, "tray-init");
        t.setDaemon(true);
        t.start();
    }

    private void stopTray() {
        trayGeneration++;
        if (tray != null) {
            tray.dispose();
            tray = null;
        }
        trayStatus.setText("");
        updateImplicitExit();
        showWindow(); // never leave a hidden window with no icon to bring it back
    }

    /** Hiding the window must not end the app while the tray can bring it back. */
    private void updateImplicitExit() {
        Platform.setImplicitExit(!closeHidesWindow());
    }

    private void showWindow() {
        stage.show();
        stage.setIconified(false);
        stage.toFront();
    }

    private void quit() {
        quitting = true;
        Platform.exit();
    }

    /** Sends the tray the current status line and menu, if either changed. */
    private void pushTray() {
        if (tray == null) {
            return;
        }
        DdcMonitor m = monitorBox.getValue();
        String tooltip = m == null ? "Pantalla" : m.name() + (trayBrightness >= 0 ? " · brightness " + trayBrightness : "");
        java.util.List<pantalla.tray.TrayMenu.Item> items = new ArrayList<>();
        items.add(pantalla.tray.TrayMenu.Item.action(pantalla.tray.TrayMenu.OPEN, "Open Pantalla", true));
        if (m != null) {
            items.add(pantalla.tray.TrayMenu.Item.separator());
            List<pantalla.tray.TrayMenu.Item> levels = new ArrayList<>();
            for (int level : new int[] {10, 25, 50, 75, 100}) {
                levels.add(pantalla.tray.TrayMenu.Item.radio("brightness:" + level, level + "%", level == trayBrightness));
            }
            items.add(pantalla.tray.TrayMenu.Item.submenu("Brightness", levels));
            if (vendorAnswered.contains(Vcp.GB_PICTURE_MODE)) {
                items.add(pantalla.tray.TrayMenu.Item.submenu("Picture mode", Vcp.GB_PICTURE_MODES.stream()
                        .map(o -> pantalla.tray.TrayMenu.Item.radio("mode:" + o.value(), o.label(), o.value() == trayPictureMode))
                        .toList()));
            }
            if (!profiles.names().isEmpty()) {
                items.add(pantalla.tray.TrayMenu.Item.submenu("Apply profile", profiles.names().stream()
                        .map(n -> pantalla.tray.TrayMenu.Item.action("profile:" + n, n, true))
                        .toList()));
            }
            if (vendorAnswered.contains(Vcp.GB_KVM)) {
                items.add(pantalla.tray.TrayMenu.Item.submenu("KVM switch", Vcp.GB_KVM_PORTS.stream()
                        .map(o -> pantalla.tray.TrayMenu.Item.action("kvm:" + o.value(), "Switch to " + o.label(), true))
                        .toList()));
            }
            if (wake.isPresent()) {
                items.add(pantalla.tray.TrayMenu.Item.action("wake", "Bring the picture back", true));
            }
            items.add(pantalla.tray.TrayMenu.Item.action("undo", "Back to when Pantalla opened",
                    sessionStart.containsKey(m.name())));
        }
        items.add(pantalla.tray.TrayMenu.Item.separator());
        items.add(pantalla.tray.TrayMenu.Item.action(pantalla.tray.TrayMenu.QUIT, "Quit", true));
        pantalla.tray.TrayMenu menu = new pantalla.tray.TrayMenu(items);
        if (!tooltip.equals(lastTrayTooltip)) {
            tray.update(tooltip);
            lastTrayTooltip = tooltip;
        }
        if (!menu.equals(lastTrayMenu)) {
            tray.setMenu(menu);
            lastTrayMenu = menu;
        }
    }

    private void onTrayAction(String id) {
        DdcMonitor m = monitorBox.getValue();
        if (m == null) {
            return;
        }
        if (id.startsWith("brightness:")) {
            int level = Integer.parseInt(id.substring("brightness:".length()));
            worker.write(m, Vcp.BRIGHTNESS, level);
            reread(m, Vcp.BRIGHTNESS);
            status("Set brightness to " + level);
        } else if (id.startsWith("mode:") && vendorAnswered.contains(Vcp.GB_PICTURE_MODE)) {
            int mode = Integer.parseInt(id.substring("mode:".length()));
            worker.write(m, Vcp.GB_PICTURE_MODE, mode);
            worker.submit(() -> {
                Thread.sleep(500);
                return null;
            }, ignored -> readAll(m, "Switched picture mode from the tray"));
        } else if (id.startsWith("kvm:")) {
            showWindow(); // the confirmation needs the window
            switchKvm(Integer.parseInt(id.substring("kvm:".length())));
        } else if (id.equals("wake")) {
            bringPictureBack();
        } else if (id.startsWith("profile:")) {
            applyProfile(id.substring("profile:".length()));
        } else if (id.equals("undo") && sessionStart.containsKey(m.name())) {
            restore(m, sessionStart.get(m.name()));
        }
    }

    // ---------------------------------------------------------- shared monitor

    private final java.util.Optional<pantalla.os.DisplayWake.Method> wake = pantalla.os.DisplayWake.here();
    /** How long the display stays off: what reliably retrained the FI32U's DisplayPort link. */
    private static final long WAKE_OFF_MILLIS = Wake.OFF_MILLIS;
    private volatile boolean waking;

    /**
     * Turns this computer's display output off and on once, which makes the graphics card retrain
     * its DisplayPort link: for a shared monitor that came back from the other computer showing
     * "no signal". Only when asked: cycling while the monitor shows the other computer doesn't
     * help, and its "off" moments can send the monitor to standby or back to the other input.
     */
    private void bringPictureBack() {
        if (wake.isEmpty() || waking) {
            return;
        }
        waking = true;
        status("Turning the display off and on to bring the picture back…");
        Thread t = new Thread(() -> {
            try {
                pantalla.os.DisplayWake.cycle(wake.get(), WAKE_OFF_MILLIS);
                Platform.runLater(() -> status("Display turned back on"));
            } catch (IOException | InterruptedException e) {
                Platform.runLater(() -> showError(e));
            } finally {
                waking = false;
            }
        }, "display-wake");
        t.setDaemon(true);
        t.start();
    }

    /** The command a keyboard shortcut should run: the installed launcher, or the JavaFX-free Wake class. */
    private static String wakeCommand() {
        String launcher = System.getProperty("jpackage.app-path");
        if (launcher != null && !launcher.isBlank()) {
            return "\"" + launcher + "\" " + WAKE_ARG;
        }
        String java = ProcessHandle.current().info().command().orElse("java");
        String modulePath = System.getProperty("jdk.module.path", "target/classes:target/lib");
        return "\"" + java + "\" -p \"" + modulePath + "\" -m pantalla/pantalla.Wake";
    }

    /**
     * KVM switch buttons. Actions rather than a selection: on the FI32U the code reads 0 whichever
     * port is active, and the monitor only takes the switch from the computer it's showing.
     */
    private Node kvmCard() {
        HBox buttons = new HBox(8);
        for (Vcp.Option port : Vcp.GB_KVM_PORTS) {
            Button b = withIcon(new Button("Switch to " + port.label()), Material2MZ.SWAP_HORIZ);
            b.setOnAction(e -> switchKvm(port.value()));
            buttons.getChildren().add(b);
        }
        // greyed out until the monitor answers the KVM code
        Feature f = new Feature(Vcp.GB_KVM, buttons) {
            @Override
            void show(VcpReply r) {
            }
        };
        features.add(f);
        return vendorCard("KVM switch", GIGABYTE, buttons,
                hint("Moves the screen, keyboard and mouse to the computer on that USB port, as set in the "
                        + "monitor's KVM Wizard. To come back, use the monitor's buttons or the other computer: "
                        + "the monitor only takes the switch from the computer it's showing."));
    }

    private void switchKvm(int port) {
        DdcMonitor m = monitorBox.getValue();
        String label = port == 0 ? "USB-B" : "USB-C";
        if (m != null && vendorAnswered.contains(Vcp.GB_KVM) && confirm("Switch the KVM to " + label + "?",
                "The screen, keyboard and mouse move to the computer on the monitor's " + label + " port. "
                        + "Switch back with the monitor's buttons or from that computer.", "Switch", true)) {
            worker.write(m, Vcp.GB_KVM, port);
            status("Switched the KVM to " + label);
        }
    }

    private Node sharedCard() {
        Button now = withIcon(new Button("Bring the picture back"), Material2MZ.SETTINGS_BRIGHTNESS);
        now.setDisable(wake.isEmpty());
        now.setOnAction(e -> bringPictureBack());

        TextField command = new TextField(wakeCommand());
        command.setEditable(false);
        command.getStyleClass().add(Styles.TEXT_SMALL);
        HBox.setHgrow(command, Priority.ALWAYS);
        Button copy = withIcon(new Button("Copy"), Material2AL.CONTENT_COPY);
        copy.setOnAction(e -> {
            javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
            content.putString(command.getText());
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
            status("Copied the command");
        });
        HBox commandRow = new HBox(8, command, copy);
        commandRow.setAlignment(Pos.CENTER_LEFT);

        if (wake.isEmpty()) {
            return card("Shared monitor", now, hint("Not available on this desktop (GNOME, KDE and X11 only)."));
        }
        return card("Shared monitor",
                hint("With the monitor connected to two computers, switching back to this one can leave "
                        + "\"no signal\" until the graphics card resyncs. This turns the display off for 3 seconds "
                        + "and back on (" + wake.get().name() + "), which brings the picture back."),
                now,
                hint("The screen is black when you need this, so give it a keyboard shortcut: in your "
                        + "desktop's keyboard settings, add a custom shortcut that runs:"),
                commandRow);
    }

    // ---------------------------------------------------------------- startup

    private final pantalla.os.Autostart autostart = pantalla.os.Autostart.here();

    /** Rewrites a start-at-login entry that runs but names another launcher or option (never turns one on). */
    private void refreshAutostart() {
        Thread t = new Thread(() -> autostart.refresh(settings.autostartInTray()), "autostart");
        t.setDaemon(true);
        t.start();
    }

    private Node startupCard() {
        javafx.scene.control.CheckBox atLogin = new javafx.scene.control.CheckBox("Start Pantalla when you log in");
        javafx.scene.control.CheckBox inTray = new javafx.scene.control.CheckBox(
                "Start in the tray, without opening the window");
        inTray.setSelected(settings.autostartInTray());
        Label note = hint("");
        note.managedProperty().bind(note.textProperty().isNotEmpty());
        note.visibleProperty().bind(note.textProperty().isNotEmpty());
        atLogin.setDisable(true);
        inTray.setDisable(true);

        boolean[] updating = {false};
        java.util.function.Consumer<pantalla.os.Autostart.Result> show = result -> {
            updating[0] = true;
            atLogin.setSelected(result == pantalla.os.Autostart.Result.ON);
            updating[0] = false;
            boolean installed = result != pantalla.os.Autostart.Result.NOT_INSTALLED;
            atLogin.setDisable(!installed);
            inTray.setDisable(!installed || !atLogin.isSelected());
            note.setText(switch (result) {
                case NOT_INSTALLED -> "Available in the installed app (.deb, .rpm, .msi, .dmg or the portable zip); "
                        + "this copy is running from source.";
                case FAILED -> "Couldn't change the startup entry. Your system's own startup settings may be locked.";
                default -> "";
            });
        };
        Runnable apply = () -> {
            boolean on = atLogin.isSelected();
            boolean tray = inTray.isSelected();
            atLogin.setDisable(true);
            worker.submit(() -> autostart.set(on, tray), result -> {
                show.accept(result);
                status(result == pantalla.os.Autostart.Result.ON ? "Pantalla will start when you log in"
                        : result == pantalla.os.Autostart.Result.OFF ? "Pantalla won't start at login" : "");
            });
        };
        atLogin.selectedProperty().addListener((obs, old, on) -> {
            if (!updating[0]) {
                apply.run();
            }
        });
        inTray.selectedProperty().addListener((obs, old, on) -> {
            try {
                settings.setAutostartInTray(on);
            } catch (IOException e) {
                showError(e);
            }
            if (atLogin.isSelected()) {
                apply.run();
            }
        });
        worker.submit(autostart::state, show);

        return card("Startup", atLogin, inTray, note,
                hint("Turning it off in your desktop's own startup settings is respected here too."));
    }

    private Node trayCard() {
        javafx.scene.control.CheckBox show = new javafx.scene.control.CheckBox("Show an icon in the system tray");
        show.setSelected(settings.tray());
        javafx.scene.control.CheckBox close = new javafx.scene.control.CheckBox(
                "Closing the window keeps Pantalla running in the tray");
        close.setSelected(settings.closeToTray());
        close.disableProperty().bind(show.selectedProperty().not());
        show.selectedProperty().addListener((obs, old, on) -> {
            try {
                settings.setTray(on);
            } catch (IOException e) {
                showError(e);
            }
            if (on) {
                startTray();
            } else {
                stopTray();
            }
        });
        close.selectedProperty().addListener((obs, old, on) -> {
            try {
                settings.setCloseToTray(on);
            } catch (IOException e) {
                showError(e);
            }
            updateImplicitExit();
        });
        return card("Tray", show, close, trayStatus,
                hint("The tray menu sets brightness and picture mode, applies profiles and undoes changes "
                        + "without opening the window."));
    }

    // ---------------------------------------------------------------- layout

    // ------------------------------------------------------------------ icons

    /** Sidebar icons, by page name. */
    private static final Map<String, Ikon> PAGE_ICONS = Map.of(
            "Picture", Material2AL.BRIGHTNESS_6,
            "Gaming", Material2MZ.SPORTS_ESPORTS,
            "Color", Material2MZ.PALETTE,
            "Input", Material2MZ.SETTINGS_INPUT_HDMI,
            "Audio", Material2MZ.VOLUME_UP,
            "Profiles", Material2AL.BOOKMARKS,
            "History", Material2AL.HISTORY,
            "System", Material2MZ.SETTINGS,
            "About", Material2AL.INFO);

    /** Card header icons, by card title. */
    private static final Map<String, Ikon> CARD_ICONS = Map.ofEntries(
            Map.entry("Picture", Material2AL.BRIGHTNESS_6),
            Map.entry("Picture mode", Material2AL.IMAGE),
            Map.entry("Gaming", Material2MZ.SPORTS_ESPORTS),
            Map.entry("Tone", Material2MZ.TONALITY),
            Map.entry("6 axis color", Material2AL.COLOR_LENS),
            Map.entry("Preset", Material2MZ.STYLE),
            Map.entry("Gain", Material2MZ.TUNE),
            Map.entry("Black level", Material2AL.INVERT_COLORS),
            Map.entry("Input", Material2MZ.SETTINGS_INPUT_HDMI),
            Map.entry("Audio", Material2MZ.VOLUME_UP),
            Map.entry("Shared monitor", Material2AL.DEVICES),
            Map.entry("KVM switch", Material2MZ.SWAP_HORIZ),
            Map.entry("Game Assist", Material2AL.GPS_FIXED),
            Map.entry("Profiles", Material2AL.BOOKMARKS),
            Map.entry("History", Material2AL.HISTORY),
            Map.entry("Information", Material2AL.COMPUTER),
            Map.entry("Tray", Material2AL.DESKTOP_WINDOWS),
            Map.entry("Startup", Material2MZ.POWER_SETTINGS_NEW),
            Map.entry("Factory reset", Material2MZ.SETTINGS_BACKUP_RESTORE),
            Map.entry("Power", Material2MZ.POWER_SETTINGS_NEW),
            Map.entry("About", Material2AL.INFO),
            Map.entry("Credits", Material2AL.FLARE),
            Map.entry("License", Material2AL.DETAILS));

    /** A path with the home folder written as ~. */
    private static String friendlyPath(java.nio.file.Path path) {
        String home = System.getProperty("user.home");
        String p = path.toString();
        return home != null && p.startsWith(home) ? "~" + p.substring(home.length()) : p;
    }

    private static FontIcon icon(Ikon ikon) {
        return new FontIcon(ikon);
    }

    private static <B extends javafx.scene.control.ButtonBase> B withIcon(B button, Ikon ikon) {
        button.setGraphic(icon(ikon));
        return button;
    }

    /** What an empty list shows: an icon, what's missing, and how to fill it. */
    private static Node emptyState(Ikon ikon, String title, String hint) {
        FontIcon big = icon(ikon);
        big.getStyleClass().add("empty-icon");
        Label t = new Label(title);
        t.getStyleClass().add(Styles.TEXT_BOLD);
        Label h = new Label(hint);
        h.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        h.setWrapText(true);
        h.setMaxWidth(320);
        h.setAlignment(Pos.CENTER);
        h.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        VBox box = new VBox(6, big, t, h);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    private Node header() {
        Label title = new Label("Pantalla");
        title.getStyleClass().add(Styles.TITLE_3);
        var logoStream = App.class.getResourceAsStream("icon-64.png");
        if (logoStream != null) {
            javafx.scene.image.ImageView logo = new javafx.scene.image.ImageView(new javafx.scene.image.Image(logoStream));
            logo.setFitWidth(30);
            logo.setFitHeight(30);
            logo.setSmooth(true);
            title.setGraphic(logo);
            title.setGraphicTextGap(10);
        }

        monitorBox.setPromptText("Looking for monitors…");
        monitorBox.setMaxWidth(Double.MAX_VALUE);
        monitorBox.valueProperty().addListener((obs, old, m) -> {
            if (m != null) {
                pollSupported = true;
                vendorAnswered.clear();
                vendorMissing.clear();
                refreshHistory();
                readAll(m, null);
                if (!sessionStart.containsKey(m.name())) {
                    snapshot(m, "Opened the app", start -> {
                        sessionStart.put(m.name(), start);
                        pushTray();
                    });
                }
            }
        });
        HBox.setHgrow(monitorBox, Priority.ALWAYS);

        refreshButton.setOnAction(e -> discover());
        refreshButton.setTooltip(new Tooltip("Look for monitors again and re-read their settings"));

        withIcon(refreshButton, Material2MZ.REFRESH);
        Button themeButton = new Button();
        themeButton.getStyleClass().addAll(Styles.FLAT, Styles.BUTTON_ICON);
        Runnable themeIcon = () -> {
            themeButton.setGraphic(icon(dark ? Material2MZ.WB_SUNNY : Material2MZ.NIGHTS_STAY));
            themeButton.setTooltip(new Tooltip(dark ? "Switch to the light theme" : "Switch to the dark theme"));
        };
        themeIcon.run();
        themeButton.setOnAction(e -> {
            dark = !dark;
            applyTheme();
            themeIcon.run();
        });

        HBox picker = new HBox(8, monitorBox, refreshButton);
        picker.setAlignment(Pos.CENTER_LEFT);
        picker.setMaxWidth(480);
        HBox.setHgrow(picker, Priority.ALWAYS);

        HBox header = new HBox(16, title, picker, new Spacer(), themeButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(16, 20, 16, 24));
        return header;
    }

    private Node nav(Map<String, Node> pageMap) {
        VBox nav = new VBox();
        nav.getStyleClass().add("nav");
        ToggleGroup group = new ToggleGroup();
        pageMap.forEach((name, page) -> {
            ToggleButton b = new ToggleButton(name);
            if (PAGE_ICONS.containsKey(name)) {
                b.setGraphic(icon(PAGE_ICONS.get(name)));
                b.setGraphicTextGap(10);
            }
            b.setUserData(name);
            b.setToggleGroup(group);
            b.setMaxWidth(Double.MAX_VALUE);
            nav.getChildren().add(b);
        });
        group.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (selected == null) {
                group.selectToggle(old); // always keep one page selected
                return;
            }
            pageMap.forEach((name, page) -> page.setVisible(name.equals(selected.getUserData())));
        });
        group.selectToggle(group.getToggles().getFirst());
        return nav;
    }

    private static Node page(Node... cards) {
        VBox box = new VBox(16, cards);
        box.setPadding(new Insets(0, 24, 20, 8));
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page");
        return scroll;
    }

    private Node statusBar() {
        statusLabel.getStyleClass().add(Styles.TEXT_MUTED);
        statusLabel.setWrapText(true);
        statusLabel.setGraphic(icon(Material2AL.INFO));
        statusLabel.setGraphicTextGap(8);
        HBox bar = new HBox(statusLabel);
        bar.setPadding(new Insets(8, 24, 12, 24));
        return bar;
    }

    /**
     * A titled card. A plain VBox styled like AtlantaFX's Card ({@code .pcard} in app.css):
     * Card measures its height as if wrapped text were one line, which clipped longer notes.
     */
    private static VBox card(String title, Node... rows) {
        Label header = new Label(title);
        header.getStyleClass().add(Styles.TITLE_4);
        if (CARD_ICONS.containsKey(title)) {
            FontIcon i = icon(CARD_ICONS.get(title));
            i.getStyleClass().add("card-icon");
            header.setGraphic(i);
            header.setGraphicTextGap(10);
        }
        HBox headerRow = new HBox(10, header);
        headerRow.setAlignment(Pos.CENTER_LEFT);
        headerRow.getStyleClass().add("pcard-header");
        VBox body = new VBox(12, rows);
        VBox card = new VBox(14, headerRow, body);
        card.getStyleClass().add("pcard");
        return card;
    }

    /**
     * A card of manufacturer-specific settings, badged so it's clear they aren't standard
     * DDC/CI and only work on that maker's monitors.
     */
    private static VBox vendorCard(String title, String vendor, Node... rows) {
        VBox card = card(title, rows);
        Label badge = new Label(vendor + " only");
        badge.getStyleClass().add("vendor-badge");
        Tooltip.install(badge, new Tooltip("Uses " + vendor + "'s own DDC/CI codes. "
                + "Greyed out on monitors that don't answer them."));
        ((HBox) card.getChildren().getFirst()).getChildren().add(badge);
        return card;
    }

    private static Label hint(String text) {
        Label label = new Label(text);
        label.getStyleClass().addAll(Styles.TEXT_SMALL, Styles.TEXT_MUTED);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE); // otherwise wrapped lines spill out of the card
        return label;
    }

    private static Label infoValue() {
        Label label = new Label("–");
        label.getStyleClass().add("info-value");
        return label;
    }

    /**
     * A labelled row. HBox (unlike GridPane) asks a wrapping child such as a FlowPane
     * for its height at the width it actually gets, so wrapped buttons don't overflow.
     */
    private static HBox row(String name, Node control, Node trailing) {
        Label label = new Label(name);
        label.setMinWidth(130);
        label.setPrefWidth(130);
        HBox.setHgrow(control, Priority.ALWAYS);
        if (control instanceof Region r) {
            r.setMaxWidth(Double.MAX_VALUE);
        }
        HBox row = new HBox(12, label, control);
        if (trailing instanceof Label t) {
            t.setMinWidth(36);
            t.setAlignment(Pos.CENTER_RIGHT);
            row.getChildren().add(t);
        } else if (trailing != null) {
            row.getChildren().add(trailing);
        }
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    // -------------------------------------------------------------- features

    /** One VCP feature bound to a control. */
    private abstract static class Feature {
        final int code;
        final Node node;
        boolean updating;

        Feature(int code, Node node) {
            this.code = code;
            this.node = node;
        }

        abstract void show(VcpReply reply);

        void unavailable(String why) {
            node.setDisable(true);
            Tooltip.install(node, new Tooltip(why));
        }

        void available() {
            node.setDisable(false);
        }
    }

    private Node level(String name, int code) {
        return level(name, code, 0);
    }

    /**
     * A slider. {@code fixedMax} (when > 0) overrides the maximum the monitor reports. Values
     * read back scaled (see {@link Vcp#readScale}) are shown and written in the menu's units.
     */
    private Node level(String name, int code, int fixedMax) {
        int scale = Vcp.readScale(code);
        Slider slider = new Slider(0, 100, 0);
        slider.setBlockIncrement(1);
        slider.setMaxWidth(Double.MAX_VALUE);
        sliders.add(slider);
        TextField value = valueField(slider, name);
        Node control = slider;
        if (code == Vcp.BRIGHTNESS) {
            FontIcon low = icon(Material2AL.BRIGHTNESS_LOW);
            FontIcon high = icon(Material2AL.BRIGHTNESS_HIGH);
            low.getStyleClass().add("slider-end-icon");
            high.getStyleClass().add("slider-end-icon");
            HBox.setHgrow(slider, Priority.ALWAYS);
            HBox withIcons = new HBox(6, low, slider, high);
            withIcons.setAlignment(Pos.CENTER_LEFT);
            control = withIcons;
        }
        HBox node = row(name, control, value);

        Feature f = new Feature(code, node) {
            @Override
            void show(VcpReply r) {
                updating = true;
                // Some monitors report a max below the real range (the FI32U says 100 for
                // RGB gains it reports as 119–128); widen the slider rather than clip.
                int shown = r.current() / scale;
                int max = fixedMax > 0 ? fixedMax : r.max() > 0 && r.current() <= r.max() ? r.max() : 255;
                slider.setMax(max);
                slider.setValue(shown);
                value.setText(Integer.toString(shown));
                updating = false;
            }
        };
        slider.valueProperty().addListener((obs, old, v) -> {
            int n = (int) Math.round(v.doubleValue());
            value.setText(Integer.toString(n));
            if (!f.updating && monitorBox.getValue() != null) {
                worker.write(monitorBox.getValue(), code, n);
                if (code == Vcp.BRIGHTNESS && !slider.isValueChanging()) {
                    trayBrightness = n;
                    pushTray();
                }
            }
        });
        features.add(f);
        return node;
    }

    /**
     * The number beside a slider, which can also be typed into: Enter or leaving the field moves
     * the slider there (clamped to its range), which then writes it like a drag would; Escape
     * puts back the current value. Digits only.
     */
    private static TextField valueField(Slider slider, String name) {
        TextField field = new TextField("–");
        field.getStyleClass().add("slider-value");
        field.setPrefColumnCount(3);
        field.setMinWidth(56);
        field.setMaxWidth(56);
        field.setAlignment(Pos.CENTER_RIGHT);
        field.setTooltip(new Tooltip("Type a value and press Enter"));
        field.setAccessibleText(name + " value");
        field.setTextFormatter(new javafx.scene.control.TextFormatter<String>(
                change -> change.getControlNewText().matches("\\d{0,5}|–") ? change : null));
        Runnable revert = () -> field.setText(Integer.toString((int) Math.round(slider.getValue())));
        Runnable commit = () -> {
            String text = field.getText().strip();
            if (text.isEmpty() || text.equals("–")) {
                revert.run();
                return;
            }
            int typed = Integer.parseInt(text);
            int clamped = (int) Math.max(slider.getMin(), Math.min(slider.getMax(), typed));
            if (clamped == (int) Math.round(slider.getValue())) {
                revert.run(); // unchanged (or clamped back to where it is): just tidy the text
            } else {
                slider.setValue(clamped);
            }
        };
        field.setOnAction(e -> commit.run());
        field.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused) {
                commit.run();
            }
        });
        field.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                revert.run();
                e.consume();
            }
        });
        return field;
    }

    private Node choice(String name, int code, List<Vcp.Option> options, boolean confirm) {
        ToggleGroup group = new ToggleGroup();
        Map<Integer, ToggleButton> buttons = new LinkedHashMap<>();
        FlowPane pane = new FlowPane(6, 6);
        for (Vcp.Option option : options) {
            ToggleButton b = new ToggleButton(option.label());
            b.setUserData(option);
            b.setToggleGroup(group);
            buttons.put(option.value(), b);
            pane.getChildren().add(b);
        }
        HBox node = row(name, pane, null);

        Feature f = new Feature(code, node) {
            @Override
            void show(VcpReply r) {
                updating = true;
                group.selectToggle(buttons.get(r.option()));
                updating = false;
            }
        };
        group.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (f.updating) {
                return;
            }
            if (selected == null) {
                // keep one option selected: clicking the active button again does nothing
                f.updating = true;
                group.selectToggle(old);
                f.updating = false;
                return;
            }
            Vcp.Option option = (Vcp.Option) selected.getUserData();
            DdcMonitor monitor = monitorBox.getValue();
            if (monitor == null) {
                return;
            }
            if (confirm && !confirm("Switch to " + option.label() + "?",
                    "If this computer isn't connected to " + option.label() + ", this screen goes dark. "
                            + "The monitor only takes input changes from the computer it's showing, so switch "
                            + "back with its buttons or from the other computer.",
                    "Switch input", true)) {
                f.updating = true;
                group.selectToggle(old);
                f.updating = false;
                return;
            }
            worker.write(monitor, code, option.value());
            status("Set " + name.toLowerCase() + " to " + option.label());
            if (code == Vcp.COLOR_PRESET) {
                // a preset changes the temperature and the gains
                reread(monitor, Vcp.COLOR_TEMP_REQUEST, Vcp.RED_GAIN, Vcp.GREEN_GAIN, Vcp.BLUE_GAIN);
            } else if (code == Vcp.GB_COLOR_TEMP) {
                // each color temperature has its own R/G/B levels
                reread(monitor, Vcp.GB_USER_RED, Vcp.GB_USER_GREEN, Vcp.GB_USER_BLUE);
            } else if (code == Vcp.GB_AIM_STABILIZER) {
                showBrightnessLock(option.value() == 1);
            } else if (code == Vcp.GB_PICTURE_MODE) {
                // every picture mode has its own settings: give the monitor a moment, then re-read all
                worker.submit(() -> {
                    Thread.sleep(500);
                    return null;
                }, ignored -> readAll(monitor, "Switched to picture mode " + option.label()));
            }
        });
        features.add(f);
        return node;
    }

    /** A read-only value. */
    private Node info(String name, int code, IntFunction<String> format, boolean useOption) {
        Label value = infoValue();
        Feature f = new Feature(code, value) {
            @Override
            void show(VcpReply r) {
                value.setText(format.apply(useOption ? r.option() : r.current()));
            }

            @Override
            void unavailable(String why) {
                value.setText("Not reported");
            }
        };
        features.add(f);
        return row(name, value, null);
    }

    private Node colorTemperature() {
        // 0x0B (Kelvin per step) is read before 0x0C so the temperature can be converted.
        features.add(new Feature(Vcp.COLOR_TEMP_INCREMENT, new Region()) {
            @Override
            void show(VcpReply r) {
                kelvinPerStep = r.current() > 0 ? r.current() : 100;
            }
        });
        return info("Temperature", Vcp.COLOR_TEMP_REQUEST, v -> (3000 + v * kelvinPerStep) + " K", false);
    }

    // ------------------------------------------------------------------ about

    private static final String AUTHOR = "Adrián De León";
    private static final String GIGABYTE = "Gigabyte / AORUS";
    private static final String AUTHOR_URL = "https://www.adeleon.dev";

    private Node aboutCard() {
        java.util.Properties about = new java.util.Properties();
        try (var in = App.class.getResourceAsStream("about.properties")) {
            if (in != null) {
                about.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {
            // shown as "unknown" below
        }
        String projectUrl = about.getProperty("url", "https://github.com/adriandeleon/Pantalla");

        Label name = new Label("Pantalla");
        name.getStyleClass().add(Styles.TITLE_2);
        Label tagline = new Label("Control your monitor's settings over DDC/CI.");
        tagline.getStyleClass().add(Styles.TEXT_MUTED);

        return card("About",
                new VBox(4, name, tagline),
                row("Version", infoText(about.getProperty("version", "unknown")), null),
                row("Copyright", infoText("© 2026 " + AUTHOR), null),
                row("License", infoText("MIT"), null),
                row("Author", link(AUTHOR_URL), null),
                row("Source", link(projectUrl), null),
                row("Runtime", infoText("Java " + Runtime.version() + " · JavaFX "
                        + System.getProperty("javafx.runtime.version", "?") + " · "
                        + System.getProperty("os.name") + " " + System.getProperty("os.arch")), null),
                hint("Built with JavaFX and AtlantaFX, on protocol work by many others: see Credits below. "
                        + "Pantalla is not affiliated with any monitor maker; Gigabyte and AORUS are "
                        + "trademarks of their owners."));
    }

    /** A card showing a bundled text file (LICENSE, NOTICE). */
    private Node textCard(String title, String resource) {
        String text;
        try (var in = App.class.getResourceAsStream(resource)) {
            text = in == null ? "See " + resource + " in the source repository." : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            text = "See " + resource + " in the source repository.";
        }
        javafx.scene.control.TextArea area = new javafx.scene.control.TextArea(text);
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefRowCount(14);
        area.getStyleClass().add(Styles.TEXT_SMALL);
        return card(title, area);
    }

    private static Label infoText(String text) {
        Label l = infoValue();
        l.setText(text);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    private javafx.scene.control.Hyperlink link(String url) {
        javafx.scene.control.Hyperlink link = new javafx.scene.control.Hyperlink(url.replaceFirst("^https://", ""));
        link.setOnAction(e -> getHostServices().showDocument(url));
        return link;
    }

    private Node infoCard() {
        return card("Information",
                row("Model", infoModel, null),
                row("Connection", infoConnection, null),
                info("Refresh rate", Vcp.VERTICAL_FREQUENCY, v -> "%.2f Hz".formatted(v / 100.0), false),
                info("Scaling", Vcp.DISPLAY_SCALING, Vcp::scalingName, true),
                info("Firmware", Vcp.FIRMWARE_LEVEL, App::version, false),
                info("Controller", Vcp.CONTROLLER_TYPE, Vcp::controllerName, true),
                info("MCCS version", Vcp.VCP_VERSION, App::version, false));
    }

    private static String version(int v) {
        return ((v >> 8) & 0xFF) + "." + (v & 0xFF);
    }

    private Node resetCard() {
        Button brightness = resetButton("Brightness & contrast", Vcp.RESTORE_BRIGHTNESS_CONTRAST,
                "Restore factory brightness and contrast?", "Other settings stay as they are.");
        Button color = resetButton("Color", Vcp.RESTORE_COLOR,
                "Restore factory color settings?", "Preset, gains and black levels go back to their defaults.");
        Button all = resetButton("Everything", Vcp.RESTORE_FACTORY,
                "Restore all factory settings?",
                "Every setting on the monitor is reset, including ones this app doesn't show.");
        brightness.getStyleClass().add(Styles.DANGER);
        color.getStyleClass().add(Styles.DANGER);
        all.getStyleClass().add(Styles.DANGER);
        FlowPane buttons = new FlowPane(8, 8, brightness, color, all);
        return card("Factory reset", buttons);
    }

    private Button resetButton(String label, int code, String question, String detail) {
        Button b = withIcon(new Button(label), Material2MZ.SETTINGS_BACKUP_RESTORE);
        b.setOnAction(e -> {
            DdcMonitor m = monitorBox.getValue();
            if (m == null || !confirm(question, detail + " Your current settings are saved in History first.",
                    "Reset", true)) {
                return;
            }
            status("Resetting " + label.toLowerCase() + "…");
            snapshot(m, "Before factory reset (" + label.toLowerCase() + ")", before -> worker.submit(() -> {
                m.set(code, 1);
                Thread.sleep(1500); // the monitor needs a moment before it answers again
                return null;
            }, ignored -> readAll(m, "Reset " + label.toLowerCase() + " to factory settings")));
        });
        return b;
    }

    private Node powerRow() {
        Button off = withIcon(new Button("Put display in standby"), Material2MZ.POWER_SETTINGS_NEW);
        off.getStyleClass().add(Styles.DANGER);
        off.setOnAction(e -> {
            DdcMonitor m = monitorBox.getValue();
            if (m != null && confirm("Put " + m.name() + " in standby?",
                    "The screen turns off. Wake it with the monitor's power button.", "Standby", true)) {
                worker.write(m, Vcp.POWER_MODE, Vcp.POWER_STANDBY);
            }
        });
        return row("Display", new HBox(off), null);
    }

    // -------------------------------------------------------------- profiles

    private Node profilesCard() {
        profileList.setPrefHeight(200);
        profileList.setPlaceholder(emptyState(Material2AL.BOOKMARKS, "No profiles yet",
                "Set the monitor up the way you like, give it a name below and save it. "
                        + "Then one click brings it back."));
        refreshProfiles();

        Button apply = withIcon(new Button("Apply"), Material2AL.CHECK);
        apply.getStyleClass().add(Styles.ACCENT);
        apply.disableProperty().bind(profileList.getSelectionModel().selectedItemProperty().isNull());
        apply.setOnAction(e -> applyProfile(profileList.getSelectionModel().getSelectedItem()));
        profileList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && profileList.getSelectionModel().getSelectedItem() != null) {
                applyProfile(profileList.getSelectionModel().getSelectedItem());
            }
        });

        Button delete = withIcon(new Button("Delete"), Material2AL.DELETE);
        delete.getStyleClass().add(Styles.DANGER);
        delete.disableProperty().bind(profileList.getSelectionModel().selectedItemProperty().isNull());
        delete.setOnAction(e -> {
            String name = profileList.getSelectionModel().getSelectedItem();
            if (name != null && confirm("Delete profile \"" + name + "\"?", "This can't be undone.", "Delete", true)) {
                try {
                    profiles.remove(name);
                    refreshProfiles();
                    status("Deleted profile " + name);
                } catch (IOException ex) {
                    showError(ex);
                }
            }
        });

        TextField nameField = new TextField();
        nameField.setPromptText("Name, e.g. Night");
        HBox.setHgrow(nameField, Priority.ALWAYS);
        Button save = withIcon(new Button("Save current settings"), Material2MZ.SAVE);
        save.disableProperty().bind(nameField.textProperty().isEmpty());
        save.setOnAction(e -> saveProfile(nameField.getText().strip(), nameField));
        nameField.setOnAction(e -> save.fire());

        HBox actions = new HBox(8, apply, delete);
        HBox saveRow = new HBox(8, nameField, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);

        return card("Profiles",
                hint("A profile stores brightness, contrast, sharpness, color preset, gains (for the User preset), "
                        + "black levels and volume. Double-click a profile to apply it."),
                profileList, actions, saveRow,
                hint("Saved in " + friendlyPath(profiles.file())));
    }

    private void refreshProfiles() {
        pushTray();
        String selected = profileList.getSelectionModel().getSelectedItem();
        profileList.getItems().setAll(profiles.names());
        if (selected != null) {
            profileList.getSelectionModel().select(selected);
        }
    }

    private void saveProfile(String name, TextField field) {
        DdcMonitor m = monitorBox.getValue();
        if (m == null || name.isEmpty()) {
            return;
        }
        if (profiles.names().stream().anyMatch(name::equalsIgnoreCase)
                && !confirm("Replace profile \"" + name + "\"?", "It will be overwritten with the current settings.",
                        "Replace", false)) {
            return;
        }
        status("Reading current settings…");
        worker.submit(() -> readValues(m), values -> {
            try {
                profiles.put(name, values);
                field.clear();
                refreshProfiles();
                profileList.getSelectionModel().select(name);
                status("Saved profile " + name);
            } catch (IOException e) {
                showError(e);
            }
        });
    }

    private void applyProfile(String name) {
        DdcMonitor m = monitorBox.getValue();
        if (m == null || name == null) {
            return;
        }
        status("Applying " + name + "…");
        snapshot(m, "Before applying profile " + name,
                before -> applyValues(m, profiles.get(name), "Applied profile " + name));
    }

    /** Writes stored values (a profile or snapshot), then re-reads everything. */
    private void applyValues(DdcMonitor m, Map<Integer, Integer> values, String done) {
        values.forEach((code, value) -> {
            // vendor codes only go to a monitor that has answered them
            if (!DdcPacket.isVendor(code) || vendorAnswered.contains(code)) {
                worker.write(m, code, value);
            }
        });
        boolean modeChange = values.containsKey(Vcp.GB_PICTURE_MODE) && vendorAnswered.contains(Vcp.GB_PICTURE_MODE);
        worker.submit(() -> {
            Thread.sleep(modeChange ? 600 : 300);
            return null;
        }, ignored -> readAll(m, done));
    }

    /** Reads every value a profile or snapshot can hold. Runs on the DDC thread. */
    private static Map<Integer, Integer> readValues(DdcMonitor m) {
        Map<Integer, Integer> values = new LinkedHashMap<>();
        for (int code : Profiles.CODES) {
            try {
                VcpReply r = m.get(code);
                // stored as the value a write takes, so profiles and snapshots restore as-is
                values.put(code, code == Vcp.COLOR_PRESET ? r.option() : r.current() / Vcp.readScale(code));
            } catch (DdcException e) {
                // not supported: leave it out
            }
        }
        return values;
    }

    // ---------------------------------------------------------------- history

    private Node historyCard() {
        historyList.setPrefHeight(260);
        historyList.setPlaceholder(emptyState(Material2AL.HISTORY, "No snapshots yet",
                "Pantalla saves your settings when it opens and before big changes."));

        Button start = withIcon(new Button("Back to when the app opened"), Material2MZ.UNDO);
        start.getStyleClass().add(Styles.ACCENT);
        start.setOnAction(e -> {
            DdcMonitor m = monitorBox.getValue();
            History.Snapshot s = m == null ? null : sessionStart.get(m.name());
            if (s != null) {
                restore(m, s);
            }
        });

        Button restore = withIcon(new Button("Restore"), Material2MZ.RESTORE);
        restore.disableProperty().bind(historyList.getSelectionModel().selectedItemProperty().isNull());
        restore.setOnAction(e -> restoreSelected());
        historyList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                restoreSelected();
            }
        });

        Button delete = withIcon(new Button("Delete"), Material2AL.DELETE);
        delete.getStyleClass().add(Styles.DANGER);
        delete.disableProperty().bind(historyList.getSelectionModel().selectedItemProperty().isNull());
        delete.setOnAction(e -> {
            History.Snapshot s = historyList.getSelectionModel().getSelectedItem();
            if (s != null && confirm("Delete this snapshot?", s.label() + "\n\nYou won't be able to restore it.",
                    "Delete", true)) {
                try {
                    history.remove(s);
                    refreshHistory();
                } catch (IOException ex) {
                    showError(ex);
                }
            }
        });

        TextField note = new TextField();
        note.setPromptText("Note (optional), e.g. Before trying HDR");
        HBox.setHgrow(note, Priority.ALWAYS);
        Button save = withIcon(new Button("Save snapshot now"), Material2MZ.SAVE);
        save.setOnAction(e -> {
            DdcMonitor m = monitorBox.getValue();
            if (m != null) {
                String reason = note.getText().isBlank() ? "Saved by you" : note.getText().strip();
                snapshot(m, reason, s -> {
                    note.clear();
                    status("Saved snapshot: " + s.reason());
                });
            }
        });
        note.setOnAction(e -> save.fire());

        HBox actions = new HBox(8, restore, delete);
        HBox saveRow = new HBox(8, note, save);
        saveRow.setAlignment(Pos.CENTER_LEFT);

        return card("History",
                hint("Your settings are saved when the app opens, before a profile is applied, before a factory "
                        + "reset and before a restore, so you can experiment and always go back. "
                        + "Double-click a snapshot to restore it."),
                start, historyList, actions, saveRow,
                hint("Saved in " + friendlyPath(history.file()) + " (newest " + History.LIMIT + " kept)"));
    }

    private void restoreSelected() {
        DdcMonitor m = monitorBox.getValue();
        History.Snapshot s = historyList.getSelectionModel().getSelectedItem();
        if (m != null && s != null) {
            restore(m, s);
        }
    }

    private void restore(DdcMonitor m, History.Snapshot s) {
        String when = s.time().atZone(java.time.ZoneId.systemDefault()).format(CLOCK);
        status("Restoring the " + when + " snapshot…");
        snapshot(m, "Before restoring the " + when + " snapshot",
                before -> applyValues(m, s.values(), "Restored the " + when + " snapshot (" + s.reason() + ")"));
    }

    /** Reads the current values, records them, then hands the snapshot to {@code then} on the FX thread. */
    private void snapshot(DdcMonitor m, String reason, java.util.function.Consumer<History.Snapshot> then) {
        worker.submit(() -> readValues(m), values -> {
            try {
                History.Snapshot s = history.add(m.name(), reason, values);
                refreshHistory();
                then.accept(s);
            } catch (IOException e) {
                showError(e);
            }
        });
    }

    private void refreshHistory() {
        DdcMonitor m = monitorBox.getValue();
        historyList.getItems().setAll(m == null ? List.of() : history.forMonitor(m.name()));
    }

    private void showBrightnessLock(boolean locked) {
        brightnessLocked.setVisible(locked);
        brightnessLocked.setManaged(locked);
    }

    // ------------------------------------------------------------------- I/O

    private void discover() {
        if (platform == null) {
            return;
        }
        refreshButton.setDisable(true);
        pages.setDisable(true);
        status("Looking for monitors (" + platform.description() + ")…");
        DdcMonitor previous = monitorBox.getValue();
        String previousLocation = previous == null ? null : previous.location();
        worker.submit(() -> {
            monitors.forEach(DdcMonitor::close);
            return platform.discover();
        }, found -> {
            refreshButton.setDisable(false);
            monitors.clear();
            monitors.addAll(found);
            monitorBox.getItems().setAll(found);
            if (found.isEmpty()) {
                monitorBox.setPromptText("No DDC/CI monitors found");
                status("No monitors answered. Check that DDC/CI is enabled in the monitor's menu.");
                return;
            }
            DdcMonitor select = found.stream()
                    .filter(m -> m.location().equals(previousLocation))
                    .findFirst().orElse(found.getFirst());
            monitorBox.setValue(null);
            monitorBox.setValue(select);
        });
    }

    /** Re-reads every feature. {@code done} is the status message to show afterwards (null = default). */
    private void readAll(DdcMonitor monitor, String done) {
        pages.setDisable(false);
        infoModel.setText(monitor.name());
        infoConnection.setText(monitor.location() + " · " + platform.description());
        if (done == null) {
            status("Reading settings from " + monitor.name() + "…");
        }
        features.forEach(f -> read(monitor, f));
        worker.submit(() -> null, ignored -> status(done != null ? done : monitor.name() + " · " + monitor.location()));
    }

    private void reread(DdcMonitor monitor, int... codes) {
        for (Feature f : features) {
            for (int c : codes) {
                if (f.code == c) {
                    read(monitor, f);
                }
            }
        }
    }

    private void read(DdcMonitor monitor, Feature f) {
        if (vendorMissing.contains(f.code)) {
            f.unavailable("Not supported by this monitor");
            return;
        }
        worker.submit(() -> {
            try {
                return monitor.get(f.code);
            } catch (DdcException e) {
                return e;
            }
        }, result -> {
            if (monitorBox.getValue() != monitor) {
                return;
            }
            if (result instanceof VcpReply r) {
                if (DdcPacket.isVendor(f.code)) {
                    vendorAnswered.add(f.code);
                }
                f.available();
                f.show(r);
                if (f.code == Vcp.GB_AIM_STABILIZER) {
                    showBrightnessLock(r.option() == 1);
                } else if (f.code == Vcp.BRIGHTNESS) {
                    trayBrightness = r.current();
                    pushTray();
                } else if (f.code == Vcp.GB_PICTURE_MODE) {
                    trayPictureMode = r.option();
                    pushTray();
                }
            } else {
                if (DdcPacket.isVendor(f.code) && result instanceof DdcException.Unsupported) {
                    vendorMissing.add(f.code);
                }
                f.unavailable(((Exception) result).getMessage());
            }
        });
    }

    /**
     * Checks the monitor's "new control value" flag, which it raises when someone uses its
     * buttons. Our own writes raise it too, so if we wrote anything since the previous poll,
     * the flag is taken to be ours (a button press in that same interval is caught on the next one).
     */
    private void pollForChanges() {
        DdcMonitor m = monitorBox.getValue();
        boolean dragging = sliders.stream().anyMatch(Slider::isValueChanging);
        if (m == null || dragging || !worker.idle()) {
            return;
        }
        if (!pollSupported) {
            return;
        }
        worker.submit(() -> {
            long previousPoll = lastPollNanos;
            lastPollNanos = System.nanoTime();
            try {
                if (m.get(Vcp.NEW_CONTROL_VALUE).option() != Vcp.NEW_CONTROL_CHANGED) {
                    return Boolean.FALSE;
                }
                m.set(Vcp.NEW_CONTROL_VALUE, Vcp.NEW_CONTROL_NONE);
                return worker.lastWriteNanos() < previousPoll;
            } catch (DdcException.Unsupported e) {
                return null; // monitor can't tell us: stop asking
            } catch (DdcException e) {
                return Boolean.FALSE; // a missed poll is harmless
            }
        }, changed -> {
            if (changed == null) {
                pollSupported = false;
            } else if (changed && monitorBox.getValue() == m) {
                readAll(m, "Updated from the monitor's buttons at " + LocalTime.now().format(CLOCK));
            }
        });
    }

    // ---------------------------------------------------------------- helpers

    private void applyTheme() {
        Application.setUserAgentStylesheet(dark
                ? new PrimerDark().getUserAgentStylesheet()
                : new PrimerLight().getUserAgentStylesheet());
    }

    private boolean confirm(String header, String text) {
        return confirm(header, text, "OK", false);
    }

    /**
     * Asks before doing {@code action}. The confirm button is named after the action; for a
     * {@code risky} one it's red and Enter picks Cancel, so a stray keypress can't trigger it.
     */
    private boolean confirm(String header, String text, String action, boolean risky) {
        ButtonType go = new ButtonType(action, javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        Alert alert = new Alert(risky ? Alert.AlertType.WARNING : Alert.AlertType.CONFIRMATION, text,
                ButtonType.CANCEL, go);
        alert.initOwner(stage);
        alert.setTitle("Pantalla");
        alert.setHeaderText(header);
        if (risky) {
            Button goButton = (Button) alert.getDialogPane().lookupButton(go);
            goButton.getStyleClass().add(Styles.DANGER);
            goButton.setDefaultButton(false);
            ((Button) alert.getDialogPane().lookupButton(ButtonType.CANCEL)).setDefaultButton(true);
        }
        return alert.showAndWait().filter(go::equals).isPresent();
    }

    private void status(String text) {
        statusLabel.getStyleClass().remove(Styles.DANGER);
        statusLabel.setText(text);
    }

    private void showError(Throwable t) {
        refreshButton.setDisable(false);
        String message = t.getMessage() != null ? t.getMessage() : t.toString();
        if (t.getCause() != null && t.getCause().getMessage() != null) {
            message += ": " + t.getCause().getMessage();
        }
        if (!statusLabel.getStyleClass().contains(Styles.DANGER)) {
            statusLabel.getStyleClass().add(Styles.DANGER);
        }
        statusLabel.setText(message);
    }
}
