package android.graphics;
public class Rect { public int left, top, right, bottom; public Rect() {} public Rect(int l, int t, int r, int b) { left = l; top = t; right = r; bottom = b; }
    public Rect(Rect o) { this(o.left, o.top, o.right, o.bottom); } public int width() { return right - left; } public int height() { return bottom - top; } }
