package android.graphics;
public class Typeface { public static final int NORMAL = 0; final String name; Typeface(String n) { name = n; } public static Typeface create(String n, int s) { return new Typeface(n); } }
