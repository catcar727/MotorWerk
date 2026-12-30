package android.graphics;
import java.awt.*; import java.awt.geom.*;
public class Canvas {
    public final Graphics2D g; final int w, h;
    public Canvas(Graphics2D g, int w, int h) { this.g = g; this.w = w; this.h = h;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE); }
    void apply(Paint p) { g.setColor(new java.awt.Color(p.color, true)); g.setStroke(new BasicStroke(p.sw, p.cap == Paint.Cap.ROUND ? BasicStroke.CAP_ROUND : BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)); }
    public void drawColor(int c) { g.setColor(new java.awt.Color(c, true)); g.fillRect(0, 0, w, h); }
    public void drawCircle(float x, float y, float r, Paint p) { apply(p); Shape s = new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r); if (p.style == Paint.Style.FILL) g.fill(s); else g.draw(s); }
    public void drawRoundRect(RectF o, float rx, float ry, Paint p) { apply(p); Shape s = new RoundRectangle2D.Float(o.l, o.t, o.r - o.l, o.b - o.t, rx * 2, ry * 2); if (p.style == Paint.Style.FILL) g.fill(s); else g.draw(s); }
    public void drawLine(float a, float b, float c, float d, Paint p) { apply(p); g.draw(new Line2D.Float(a, b, c, d)); }
    public void drawArc(RectF o, float start, float sweep, boolean center, Paint p) { apply(p); Shape s = new Arc2D.Float(o.l, o.t, o.r - o.l, o.b - o.t, -start, -sweep, Arc2D.OPEN); if (p.style == Paint.Style.FILL) g.fill(s); else g.draw(s); }
    public void drawText(String s, float x, float y, Paint p) { apply(p); g.setFont(p.font()); float tw = (float) g.getFontMetrics().getStringBounds(s, g).getWidth();
        float dx = p.align == Paint.Align.CENTER ? -tw / 2 : p.align == Paint.Align.RIGHT ? -tw : 0; g.drawString(s, x + dx, y); }
}
