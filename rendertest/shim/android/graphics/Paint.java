package android.graphics;
import java.awt.Font; import java.awt.font.FontRenderContext;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public enum Style { FILL, STROKE } public enum Align { LEFT, CENTER, RIGHT } public enum Cap { BUTT, ROUND }
    int color = 0xff000000; float sw = 1, size = 12; Style style = Style.FILL; Align align = Align.LEFT; Cap cap = Cap.BUTT; Typeface tf = new Typeface("sans-serif", false);
    public Paint(int f) {}
    public void setStyle(Style s) { style = s; } public void setTypeface(Typeface t) { tf = t; } public void setTextSize(float s) { size = s; }
    public void setTextAlign(Align a) { align = a; } public void setColor(int c) { color = c; } public void setStrokeCap(Cap c) { cap = c; } public void setStrokeWidth(float w) { sw = w; }
    Font font() { if (tf.name.contains("mono")) return new Font("DejaVu Sans Mono", Font.BOLD, 1).deriveFont(size); String fam = tf.name.contains("light") ? "Roboto Light" : tf.name.contains("medium") ? "Roboto Medium" : "Roboto"; Font f = new Font(tf.bold ? "Roboto" : fam, tf.bold ? Font.BOLD : Font.PLAIN, 1);
        if (!f.getFamily().toLowerCase().contains("roboto")) f = new Font("DejaVu Sans", Font.PLAIN, 1); return f.deriveFont(size); }
    public float measureText(String s) { return (float) font().getStringBounds(s, new FontRenderContext(null, true, true)).getWidth(); }
}
