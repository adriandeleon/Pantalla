package pantalla.tray;

/**
 * A platform tray / menu-bar icon showing Pantalla's icon, a tooltip and a menu.
 * Implementations must tolerate being called from the FX thread; anything slow goes to
 * their own thread. Adapted from Nux's tray package.
 */
public interface PantallaTray {

    /** Sets the tooltip and the disabled status line at the top of the menu. */
    void update(String tooltip);

    /** Replaces the menu's actions (the status line above them comes from {@link #update}). */
    void setMenu(TrayMenu actions);

    /** Removes the icon; the instance is dead afterwards. */
    void dispose();
}
