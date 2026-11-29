package pantalla.tray;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

class SniMenuModelTest {

    private static final TrayMenu MENU = new TrayMenu(List.of(
            TrayMenu.Item.action(TrayMenu.OPEN, "Open Pantalla", true),
            TrayMenu.Item.submenu("Brightness", List.of(
                    TrayMenu.Item.radio("brightness:10", "10%", false),
                    TrayMenu.Item.radio("brightness:50", "50%", true))),
            TrayMenu.Item.action("undo", "Back to when Pantalla opened", false),
            TrayMenu.Item.separator(),
            TrayMenu.Item.action(TrayMenu.QUIT, "Quit", true)));

    @Test
    void idsAreDepthFirstAfterTheStatusLine() {
        SniMenuModel model = new SniMenuModel("AORUS FI32U · brightness 50", MENU);
        // status 1, open 2, submenu 3, its radios 4 and 5, undo 6, separator 7, quit 8
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8), model.ids());
        assertEquals("brightness:50", model.actionFor(5));
        assertEquals(TrayMenu.QUIT, model.actionFor(8));
    }

    @Test
    void theStatusLineOpensTheWindow() {
        assertEquals(TrayMenu.OPEN, new SniMenuModel("x", MENU).actionFor(SniMenuModel.STATUS));
    }

    @Test
    void disabledItemsSeparatorsSubmenusAndUnknownIdsDoNothing() {
        SniMenuModel model = new SniMenuModel("x", MENU);
        assertNull(model.actionFor(6)); // disabled undo
        assertNull(model.actionFor(7)); // separator
        assertNull(model.actionFor(3)); // submenu
        assertNull(model.actionFor(99));
    }

    @Test
    void radioItemsCarryTheirState() {
        SniMenuModel model = new SniMenuModel("x", MENU);
        assertEquals("radio", model.propsFor(5).get("toggle-type").getValue());
        assertEquals(1, model.propsFor(5).get("toggle-state").getValue());
        assertEquals(0, model.propsFor(4).get("toggle-state").getValue());
    }

    @Test
    void theLayoutNestsTheSubmenu() {
        MenuLayout root = new SniMenuModel("x", MENU).layout(SniMenuModel.ROOT, -1);
        assertEquals(6, root.children.size()); // status + five top-level items
    }

    @Test
    void menusAreValues() {
        assertEquals(TrayMenu.minimal(), TrayMenu.minimal());
    }
}
