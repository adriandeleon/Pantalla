package pantalla.tray;

import java.util.List;

/**
 * The tray menu's actions, as a pure value both backends render (dbusmenu on Linux, an AWT
 * PopupMenu elsewhere). Items carry string ids that come back through the backend's action
 * callback; the status line is added by each backend from the tooltip. Value equality lets
 * the app skip re-sending an unchanged menu. Adapted from Nux.
 */
public record TrayMenu(List<Item> items) {

    public static final String OPEN = "open";
    public static final String QUIT = "quit";

    public enum Kind { ACTION, RADIO, SEPARATOR, SUBMENU }

    public record Item(Kind kind, String id, String label, boolean enabled, boolean checked, List<Item> children) {
        public Item {
            children = List.copyOf(children);
        }

        public static Item action(String id, String label, boolean enabled) {
            return new Item(Kind.ACTION, id, label, enabled, false, List.of());
        }

        public static Item radio(String id, String label, boolean checked) {
            return new Item(Kind.RADIO, id, label, true, checked, List.of());
        }

        public static Item separator() {
            return new Item(Kind.SEPARATOR, null, null, true, false, List.of());
        }

        public static Item submenu(String label, List<Item> children) {
            return new Item(Kind.SUBMENU, null, label, !children.isEmpty(), false, children);
        }
    }

    public TrayMenu {
        items = List.copyOf(items);
    }

    /** Open and Quit only: what the menu offers before the app has told it more. */
    public static TrayMenu minimal() {
        return new TrayMenu(List.of(
                Item.action(OPEN, "Open Pantalla", true), Item.separator(), Item.action(QUIT, "Quit", true)));
    }
}
