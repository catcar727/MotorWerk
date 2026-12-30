package android.graphics;
public class Typeface { public static final int NORMAL = 0, BOLD = 1; final String name; final boolean bold; Typeface(String n, boolean b) { name = n; bold = b; } public static Typeface create(String n, int s) { return new Typeface(n, s == BOLD); } }
