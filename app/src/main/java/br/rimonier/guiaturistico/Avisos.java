package br.rimonier.guiaturistico;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Notificações: o aviso de "lugar próximo" (com a história já baixada) e a
 * abertura da tela cheia com um toque.
 */
final class Avisos {

    private Avisos() {}

    /** Empurra o lugar atual para a tela cheia assim que ele é avisado. */
    static void publicarTela(Context c, String chave) {
        Prefs.de(c).setLugarAberto(chave);
        Intent i = new Intent("br.rimonier.guiaturistico.LUGAR");
        i.setPackage(c.getPackageName());
        c.sendBroadcast(i);
    }

    static void avisarLugar(Context c, Banco.Lugar l) {
        String titulo = l.titulo;
        String texto = Coletor.primeiraFrase(l.paraAviso(), 260);
        if (texto.isEmpty()) texto = "Toque para ver a história deste lugar.";

        Intent full = LugarActivity.intentPara(c, l.chave, true);
        PendingIntent pi = PendingIntent.getActivity(c, l.chave.hashCode(), full,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder b = new NotificationCompat.Builder(c, ServicoGuia.CANAL_LUGAR)
                .setSmallIcon(R.drawable.icone_guia)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(texto))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setDefaults(NotificationCompat.DEFAULT_ALL);

        Bitmap foto = baixarFoto(l.foto);
        if (foto != null) {
            b.setLargeIcon(foto);
            b.setStyle(new NotificationCompat.BigPictureStyle()
                    .bigPicture(foto).bigLargeIcon((Bitmap) null).setSummaryText(texto));
        }

        try {
            NotificationManagerCompat nm = NotificationManagerCompat.from(c);
            if (nm.areNotificationsEnabled()) {
                nm.notify(ServicoGuia.NOTIF_LUGAR, b.build());
            }
        } catch (SecurityException e) {
            Log.d("aviso" + ": " + e);
        }
        publicarTela(c, l.chave);
        // A tela cheia abre por cima mesmo com o celular na mão
        if (Prefs.de(c).avisoDeTela()) {
            Intent i = LugarActivity.intentPara(c, l.chave, true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                c.startActivity(i);
            } catch (Exception e) {
                Log.d("abrir tela" + ": " + e);
            }
        }
    }

    static Bitmap baixarFoto(String url) {
        if (url == null || !url.startsWith("http")) return null;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", "GuiaTuristico/1.0");
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            Bitmap b = BitmapFactory.decodeStream(c.getInputStream());
            if (b == null) return null;
            int lado = 520;
            float escala = Math.min((float) lado / b.getWidth(), (float) lado / b.getHeight());
            if (escala >= 1f) return b;
            return Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * escala),
                    Math.round(b.getHeight() * escala), true);
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
