package br.rimonier.guiaturistico;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Retoma o acompanhamento depois que o celular reinicia. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent intent) {
        try {
            if (Prefs.de(c).acompanharEmSegundoPlano()) {
                ServicoGuia.iniciar(c);
            }
        } catch (Exception e) {
            Log.d("boot" + ": " + e);
        }
    }
}
