package br.rimonier.guiaturistico;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Coração do app: lê o GPS em segundo plano, mantém o aviso permanente e
 * dispara o aviso de lugar próximo quando o usuário está no raio de 500 m.
 */
public class ServicoGuia extends Service implements LocationListener {

    public static final String CANAL_ANDAMENTO = "andamento";
    public static final String CANAL_LUGAR = "lugar";
    public static final String CANAL_VIGIA = "vigia";
    public static final int NOTIF_ANDAMENTO = 100;
    public static final int NOTIF_LUGAR = 101;

    /** Precisão do GPS (ms) e distância mínima (m). */
    private static final long INTERVALO_MS = 30000;
    private static final float DISTANCIA_M = 40f;
    /** Refaz a busca só se andou esta distância, ou se passou muito tempo. */
    private static final double ANDOU_M = 150;
    private static final long TEMPO_VARREDURA_MS = 20 * 60 * 1000L;
    /** Tempo entre dois avisos (evita bombardeio). */
    private static final long INTERVALO_AVISO_MS = 4 * 60 * 1000L;
    /** Se a pessoa está a menos disso do lugar, considera que já está nele. */
    private static final double DISTANCIA_DENTRO = 250;
    /** enquanto ela continua por perto, esse lugar não é avisado de novo (2 h). */
    private static final long DENTRO_MS = 2 * 60 * 60 * 1000L;


    static ServicoGuia ativo;

    private LocationManager lm;
    private Handler h;
    private PowerManager.WakeLock wl;
    private Location ultimo;
    private volatile boolean pesquisaRodando;
    private volatile boolean parar;

    static boolean estaRodando() {
        return ativo != null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ativo = this;
        h = new Handler(Looper.getMainLooper());
        criarCanais();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "PARAR".equals(intent.getAction())) {
            pararAcompanhamento(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        iniciarAvisoPermanente();
        if (!Prefs.de(this).acompanharEmSegundoPlano() || !Prefs.de(this).guiaLigado()) {
            atualizarAviso("Acompanhamento pausado. Toque para abrir o Guia Turístico.");
            return START_STICKY;
        }
        iniciarGps();
        return START_STICKY;
    }

    private void iniciarGps() {
        if (lm != null) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            atualizarAviso("Permissão de localização negada. Toque para abrir o Guia Turístico.");
            return;
        }
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        try {
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l == null) l = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            if (l != null && l.getTime() > System.currentTimeMillis() - 15 * 60 * 1000L) {
                onLocationChanged(l);
            }
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, INTERVALO_MS, DISTANCIA_M, this, Looper.getMainLooper());
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, INTERVALO_MS, DISTANCIA_M, this, Looper.getMainLooper());
            }
            atualizarAviso("Guia Turístico ativo. Ouvindo o GPS e preparando a história por perto.");
        } catch (Exception e) {
            Log.d("gps" + ": " + e);
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GuiaTuristico:gps");
            wl.setReferenceCounted(false);
        }
    }

    /** ------------------------------------------------------------------ */
    /** GPS ---------------------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    @Override
    public void onLocationChanged(Location location) {
        if (location == null) return;
        if (location.hasAccuracy() && location.getAccuracy() > 80) return;
        ultimo = location;
        Prefs p = Prefs.de(this);
        p.setUltimaCoordenada(location.getTime());
        Log.d("posição " + location.getLatitude() + "," + location.getLongitude()
                + " precisão " + location.getAccuracy());

        double mudou = Double.MAX_VALUE;
        if (Varredura.ultimaLat != 0 || Varredura.ultimaLon != 0) {
            mudou = Fontes.distancia(Varredura.ultimaLat, Varredura.ultimaLon,
                    location.getLatitude(), location.getLongitude());
        }
        long desde = System.currentTimeMillis() - p.ultimaVarredura();
        boolean valeVarrer = Varredura.ultimaLat == 0 || mudou >= ANDOU_M || desde > TEMPO_VARREDURA_MS;
        if (valeVarrer && !pesquisaRodando) {
            pesquisaRodando = true;
            final Location loc = location;
            new Thread(() -> {
                try {
                    segurar();
                    Varredura.rodar(ServicoGuia.this, loc);
                } catch (Exception e) {
                    Log.d("varredura" + ": " + e);
                } finally {
                    soltar();
                    pesquisaRodando = false;
                }
            }, "varredura").start();
        }
        verificarLugar(location);
    }

    @Override
    public void onProviderEnabled(String provider) {}

    @Override
    public void onProviderDisabled(String provider) {}

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {}

    /** ------------------------------------------------------------------ */
    /** Aviso de lugar próximo --------------------------------------------- */
    /** ------------------------------------------------------------------ */

    void verificarLugar(Location loc) {
        try {
            Prefs p = Prefs.de(this);
            Banco bd = Banco.de(this);
            int raio = p.raio();
            int tolerancia = p.tolerancia();

            Banco.Lugar atual = bd.porChave(p.chaveLugarAberto());
            if (atual != null && atual.metros > raio * 1.6) {
                p.setLugarAberto(null);
            }

            java.util.List<Banco.Lugar> perto = bd.proximos(loc.getLatitude(), loc.getLongitude(), tolerancia, 40);
            if (perto.isEmpty()) {
                atualizarAviso("Guia ativo. Nada catalogado nos próximos " + (raio / 1000.0) + " km.");
                return;
            }

            // Avisa o primeiro que tenha fato concreto e que a pessoa ainda não viu,
            // dentro do raio (ou da tolerância, só para bairro/cidade).
            // Se a pessoa está DENTRO de um lugar, ele não é avisado de novo.
            Banco.Lugar escolhido = null;
            Banco.Lugar alternativa = null;
            Banco.Lugar dentro = null;
            for (Banco.Lugar l : perto) {
                boolean noRaio = l.metros <= raio;
                boolean panoramico = ("bairro".equals(l.kind) || "cidade".equals(l.kind));
                if (!noRaio && !(panoramico && l.metros <= tolerancia)) continue;
                if (!Coletor.temSubstancia(l)) continue;
                if (l.metros < DISTANCIA_DENTRO && p.avisadoRecentemente(l.chave, DENTRO_MS)) {
                    if (dentro == null) dentro = l;
                    continue;
                }
                if (p.visitado(l.chave)) continue;
                escolhido = l;
                break;
            }
            // Já estou no lugar: o aviso fixo mostra onde estou, sem repetir o alerta
            if (escolhido == null && dentro == null) {
                for (Banco.Lugar l : perto) {
                    if (l.metros < DISTANCIA_DENTRO && p.avisadoRecentemente(l.chave, DENTRO_MS)) {
                        dentro = l;
                        break;
                    }
                }
            }
            if (escolhido == null) {
                for (Banco.Lugar l : perto) {
                    if (l.metros <= raio && Coletor.temSubstancia(l)) {
                        alternativa = l;
                        break;
                    }
                }
            }
            if (escolhido == null) escolhido = alternativa;

            if (escolhido != null && escolhido.metros <= raio) {
                p.setLugarAberto(escolhido.chave);
            }
            if (dentro != null && escolhido == null) {
                atualizarAviso("Você está em " + dentro.titulo + ". Toque para ver a história.");
            } else if (escolhido != null) {
                atualizarAviso("Perto de " + escolhido.titulo + " · " + distTexto(escolhido.metros));
            } else {
                atualizarAviso("Guia ativo. Preparando a história aqui perto.");
            }

            String regiao = p.regiaoAtual();
            boolean mesmaRegiao = regiao != null;
            long desdeLocal = System.currentTimeMillis() - p.ultimaVarreduraLocal();

            if (escolhido != null && !p.visitado(escolhido.chave)
                    && Coletor.temSubstancia(escolhido)
                    && (p.avisarFavoritos() || !escolhido.favorito)) {
                // Não avisa duas ruas do mesmo endereço no mesmo minuto
                boolean vizinho = escolhido.metros < raio * 0.45 && desdeLocal < 2 * 60 * 1000L;
                long desde = System.currentTimeMillis() - p.ultimoAviso();
                if (desde > INTERVALO_AVISO_MS && !(mesmaRegiao && vizinho)
                        && !p.avisadoRecentemente(escolhido.chave, DENTRO_MS)) {
                    p.setUltimoAviso(System.currentTimeMillis());
                    p.marcarVisitado(escolhido.chave);
                    p.marcarAvisoDe(escolhido.chave);
                    p.setLugarAberto(escolhido.chave);
                    Avisos.avisarLugar(this, escolhido);
                    bd.registrarHistorico(escolhido.chave);
                }
            }
        } catch (Exception e) {
            Log.d("verificar lugar: " + e);
        }
    }

    static String distTexto(double m) {
        if (m < 30) return "aqui perto";
        if (m < 1000) return "a " + Math.round(m / 10.0) * 10 + " m";
        return "a " + String.format(java.util.Locale.US, "%.1f", m / 1000.0) + " km";
    }

    /** ------------------------------------------------------------------ */
    /** Avisos ------------------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    private void criarCanais() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel andamento = new NotificationChannel(CANAL_ANDAMENTO, "Acompanhamento do GPS",
                NotificationManager.IMPORTANCE_LOW);
        andamento.setDescription("Aviso fixo necessário para o guia funcionar em segundo plano.");
        andamento.setShowBadge(false);
        nm.createNotificationChannel(andamento);

        NotificationChannel lugar = new NotificationChannel(CANAL_LUGAR, "História do lugar perto de você",
                NotificationManager.IMPORTANCE_HIGH);
        lugar.setDescription("Aula de história quando você passa perto de um ponto importante.");
        lugar.enableVibration(true);
        lugar.setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI, null);
        nm.createNotificationChannel(lugar);
    }

    private PendingIntent abrirApp() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void iniciarAvisoPermanente() {
        Notification n = new NotificationCompat.Builder(this, CANAL_ANDAMENTO)
                .setSmallIcon(R.drawable.icone_guia)
                .setContentTitle("Guia Turístico")
                .setContentText("Preparando a história dos lugares por perto…")
                .setContentIntent(abrirApp())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ANDAMENTO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIF_ANDAMENTO, n);
        }
    }

    void atualizarAviso(String texto) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        Notification n = new NotificationCompat.Builder(this, CANAL_ANDAMENTO)
                .setSmallIcon(R.drawable.icone_guia)
                .setContentTitle("Guia Turístico")
                .setContentText(texto)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(texto))
                .setContentIntent(abrirApp())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
        nm.notify(NOTIF_ANDAMENTO, n);
    }

    private void segurar() {
        if (wl != null && !wl.isHeld()) {
            try {
                wl.acquire(90 * 1000L);
            } catch (Exception ignored) {
            }
        }
    }

    private void soltar() {
        if (wl != null && wl.isHeld()) {
            try {
                wl.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void pararAcompanhamento(boolean definitivo) {
        if (lm != null) {
            try {
                lm.removeUpdates(this);
            } catch (Exception ignored) {
            }
            lm = null;
        }
        if (definitivo) {
            atualizarAviso("Acompanhamento pausado. Toque para abrir o Guia Turístico.");
        }
    }

    /** ------------------------------------------------------------------ */
    /** Controle externo ---------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    static void iniciar(Context c) {
        Intent i = new Intent(c, ServicoGuia.class);
        try {
            ContextCompat.startForegroundService(c, i);
        } catch (Exception e) {
            Log.d("iniciar serviço" + ": " + e);
        }
    }

    static void parar(Context c) {
        try {
            c.stopService(new Intent(c, ServicoGuia.class));
        } catch (Exception ignored) {
        }
        agendarRetomada(c);
    }

    /** Se o Android matar o serviço, o alarme traz de volta quando der. */
    static void agendarRetomada(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, ServicoGuia.class);
        PendingIntent pi = PendingIntent.getForegroundService(c, 7, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + 15 * 60 * 1000L, pi);
        } catch (Exception e) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + 15 * 60 * 1000L, pi);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onDestroy() {
        ativo = null;
        pararAcompanhamento(false);
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        agendarRetomada(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
