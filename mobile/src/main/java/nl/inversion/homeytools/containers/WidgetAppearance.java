package nl.inversion.homeytools.containers;

/** User-selected appearance for one installed widget. */
public final class WidgetAppearance {
    private final boolean showDescription;
    private final int transparency;
    private final String buttonStyle;
    private final String preset;

    public WidgetAppearance(boolean showDescription, int transparency, String buttonStyle, String preset) {
        this.showDescription = showDescription;
        this.transparency = Math.max(0, Math.min(100, transparency));
        this.buttonStyle = buttonStyle;
        this.preset = preset;
    }

    public boolean showsDescription() { return showDescription; }
    public int getTransparency() { return Math.max(0, Math.min(100, transparency)); }
    public String getButtonStyle() { return buttonStyle; }
    public String getPreset() { return preset; }
}
