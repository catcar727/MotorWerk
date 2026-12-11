package android.graphics;
public class Color { public static final int BLACK = 0xff000000, WHITE = 0xffffffff; public static int parseColor(String s) { return (int) (0xff000000L | Long.parseLong(s.substring(1), 16)); } }
