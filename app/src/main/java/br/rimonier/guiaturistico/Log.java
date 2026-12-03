package br.rimonier.guiaturistico;

class Log {

    private static final String TAG = "GuiaTuristico";

    private Log() {}

    static void d(String msg) {
        android.util.Log.d(TAG, msg);
    }

    static void i(String msg) {
        android.util.Log.i(TAG, msg);
    }

    static void w(String msg) {
        android.util.Log.w(TAG, msg);
    }

    static void d(String onde, Throwable t) {
        android.util.Log.d(TAG, onde + ": " + (t == null ? "?" : t.getClass().getSimpleName() + " " + t.getMessage()));
    }

    static void e(String onde, Throwable t) {
        android.util.Log.e(TAG, onde + ": " + (t == null ? "?" : t.getClass().getSimpleName() + " " + t.getMessage()));
    }
}
