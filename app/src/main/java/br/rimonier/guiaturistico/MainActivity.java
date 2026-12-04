package br.rimonier.guiaturistico;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.util.List;

/** Tela principal: "Onde estou", pontos por perto, busca, favoritos e ajustes. */
public class MainActivity extends Activity {

    private static final int PEDIDO_PERMISSAO = 10;

    private Prefs prefs;
    private boolean telaMapa;
    private boolean editandoCampo;
    private String rascunhoNome = "";
    private EditText campoAtual;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable atualizar = new Runnable() {
        @Override
        public void run() {
            montar();
            h.postDelayed(this, 30000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.de(this);
        Prefs.guardarVersao(this);
        Configuration.getInstance().setUserAgentValue(getPackageName());
        // A abertura da tela cheia quando o lugar foi avisado
        Intent it = getIntent();
        if (it != null && it.hasExtra("chave")) {
            irParaTela(it.getStringExtra("chave"));
        }
        montar();
        pedirPermissoes();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.hasExtra("chave")) {
            irParaTela(intent.getStringExtra("chave"));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        montar();
        h.removeCallbacks(atualizar);
        h.postDelayed(atualizar, 30000);
        // Abre a tela do lugar avisado, se a informação chegou enquanto o app estava fechado
        abrirPendente();
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(atualizar);
    }

    private void irParaTela(String chave) {
        Intent i = LugarActivity.intentPara(this, chave, true);
        startActivity(i);
    }

    private void abrirPendente() {
        String p = prefs.chavePendente();
        if (p != null) {
            prefs.setPendente(null);
            startActivity(LugarActivity.intentPara(this, p, false));
        }
    }

    /** ------------------------------------------------------------------ */
    /** Permissões --------------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    private void pedirPermissoes() {
        java.util.List<String> faltam = new java.util.ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            faltam.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            faltam.add(android.Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!faltam.isEmpty()) {
            requestPermissions(faltam.toArray(new String[0]), PEDIDO_PERMISSAO);
        } else if (prefs.acompanharEmSegundoPlano() && !ServicoGuia.estaRodando()) {
            ServicoGuia.iniciar(this);
        }
    }

    @Override
    public void onRequestPermissionsResult(int codigo, String[] p, int[] r) {
        super.onRequestPermissionsResult(codigo, p, r);
        boolean ok = true;
        for (int x : r) if (x != PackageManager.PERMISSION_GRANTED) ok = false;
        if (ok) {
            ServicoGuia.iniciar(this);
        } else {
            Toast.makeText(this, "Sem a localização o guia não consegue avisar os lugares.", Toast.LENGTH_LONG).show();
        }
        montar();
    }

    /** ------------------------------------------------------------------ */
    /** Tela ---------------------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    private Location minhaPosicao() {
        try {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) return null;
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l == null) l = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            return l;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean temInternet() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network n = cm.getActiveNetwork();
        if (n == null) return false;
        NetworkCapabilities c = cm.getNetworkCapabilities(n);
        return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private View cartao(String titulo, String texto, Runnable aoTocar) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        ll.setPadding(pad, pad, pad, pad);

        TextView t = new TextView(this);
        t.setText(titulo);
        t.setTextSize(18f);
        t.setTextColor(getColor(R.color.dourado));
        ll.addView(t);

        if (texto != null && !texto.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(texto);
            s.setTextSize(14f);
            s.setTextColor(getColor(R.color.textoSuave));
            ll.addView(s);
        }
        if (aoTocar != null) {
            ll.setClickable(true);
            ll.setBackgroundResource(android.R.drawable.list_selector_background);
            ll.setOnClickListener(v -> aoTocar.run());
        }
        return ll;
    }

    private void montar() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(getColor(R.color.fundoEscuro));
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        raiz.setPadding(pad, pad, pad, pad);
        sv.addView(raiz);

        raiz.addView(campoTopo());

        // Nome do app em uma linha só (menor) e a versão menor ainda ao lado
        LinearLayout linhaNome = new LinearLayout(this);
        linhaNome.setOrientation(LinearLayout.HORIZONTAL);
        linhaNome.setGravity(android.view.Gravity.CENTER_VERTICAL);
        linhaNome.setPadding(0, (int) (6 * getResources().getDisplayMetrics().density), 0, 0);
        TextView nomeApp = new TextView(this);
        nomeApp.setText("Guia Turístico");
        nomeApp.setTextSize(19f);
        nomeApp.setTextColor(getColor(R.color.dourado));
        nomeApp.setTypeface(null, android.graphics.Typeface.BOLD);
        nomeApp.setAllCaps(false);
        linhaNome.addView(nomeApp);
        TextView versaoApp = new TextView(this);
        versaoApp.setText("  " + Prefs.versao(this));
        versaoApp.setTextSize(11f);
        versaoApp.setTextColor(getColor(R.color.textoSuave));
        linhaNome.addView(versaoApp);
        raiz.addView(linhaNome);

        // Faixa explicando o estado da chave, para não restar dúvida
        boolean ligadoAgora = prefs.guiaLigado() && ServicoGuia.estaRodando();
        TextView faixa = new TextView(this);
        faixa.setText(ligadoAgora
                ? "● Guia LIGADO — acompanhando seu GPS"
                : "● Guia DESLIGADO — toque no botão vermelho para ligar");
        faixa.setTextSize(13f);
        faixa.setTextColor(getColor(ligadoAgora ? R.color.verdeOk : R.color.vermelho));
        faixa.setPadding(0, (int) (6 * getResources().getDisplayMetrics().density), 0, 0);
        raiz.addView(faixa);

        Banco bd = Banco.de(this);
        long agora = System.currentTimeMillis();
        long varredura = prefs.ultimaVarredura();
        String status;
        if (!ServicoGuia.estaRodando()) status = "Acompanhamento parado";
        else if (varredura == 0) status = "Ligando o GPS…";
        else status = "Guiando · atualizado " + quando(varredura);
        TextView sub = new TextView(this);
        sub.setText(Prefs.versao(this) + " · " + status + " · " + bd.contar() + " lugares guardados");
        sub.setTextSize(13f);
        sub.setTextColor(getColor(R.color.textoSuave));
        raiz.addView(sub);

        Location loc = minhaPosicao();
        if (loc != null) {
            final String onde = ondeEstou(loc);
            final Banco.Lugar lugarAqui = lugarOndeEstou(loc);
            TextView ondeT = new TextView(this);
            ondeT.setText("📍 Você está em: " + onde + (lugarAqui != null ? "  ›" : ""));
            ondeT.setTextSize(16f);
            ondeT.setTextColor(getColor(R.color.dourado));
            ondeT.setPadding(0, pad, 0, 0);
            ondeT.setClickable(true);
            ondeT.setOnClickListener(v -> abrirOndeEstou(loc, onde));
            raiz.addView(ondeT);
            TextView dica = new TextView(this);
            dica.setText(lugarAqui != null
                    ? "Toque no nome para ver os fatos deste lugar."
                    : "Toque no nome para ver a história de onde você está.");
            dica.setTextSize(11f);
            dica.setTextColor(getColor(R.color.textoSuave));
            raiz.addView(dica);
        } else {
            TextView sem = new TextView(this);
            sem.setText("📍 Sem posição do GPS ainda. Vá para uma área aberta.");
            sem.setTextColor(getColor(R.color.textoSuave));
            raiz.addView(sem);
        }

        if (!temInternet()) {
            TextView off = new TextView(this);
            off.setText("⚠️ Sem internet: mostrando o que já está guardado.");
            off.setTextColor(getColor(R.color.dourado));
            raiz.addView(off);
        }

        // Ao voltar (informação já guardada): abre na hora
        String atualChave = prefs.chaveLugarAberto();
        Banco.Lugar atual = bd.porChave(atualChave);
        if (atual != null && atual.metros < 900 && Coletor.temSubstancia(atual)) {
            View c = cartao("🏛️ " + atual.titulo,
                    "Agora · " + ServicoGuia.distTexto(atual.metros) + "\n"
                            + Coletor.primeiraFrase(atual.paraAviso(), 150),
                    () -> startActivity(LugarActivity.intentPara(this, atual.chave, false)));
            raiz.addView(c);
        }

        // Botões
        LinearLayout botoes = new LinearLayout(this);
        botoes.setOrientation(LinearLayout.HORIZONTAL);
        Button iniciar = new Button(this);
        iniciar.setText(ServicoGuia.estaRodando() && prefs.acompanharEmSegundoPlano() ? "Pausar" : "Acompanhar");
        iniciar.setOnClickListener(v -> {
            if (ServicoGuia.estaRodando() && prefs.acompanharEmSegundoPlano()) {
                prefs.setSegundoPlano(false);
                ServicoGuia.parar(this);
            } else {
                prefs.setSegundoPlano(true);
                ServicoGuia.iniciar(this);
            }
            montar();
        });
        botoes.addView(iniciar);

        Button mapaB = new Button(this);
        mapaB.setText(telaMapa ? "Lista" : "Mapa");
        mapaB.setOnClickListener(v -> {
            telaMapa = !telaMapa;
            montar();
        });
        botoes.addView(mapaB);

        Button ajustes = new Button(this);
        ajustes.setText("Ajustes");
        ajustes.setOnClickListener(v -> abrirAjustes());
        botoes.addView(ajustes);
        raiz.addView(botoes);

        if (telaMapa) {
            MapView mapa = new MapView(this);
            mapa.setTileSource(TileSourceFactory.MAPNIK);
            mapa.setMultiTouchControls(true);
            mapa.getController().setZoom(15.5);
            GeoPoint eu = loc != null ? new GeoPoint(loc.getLatitude(), loc.getLongitude())
                    : new GeoPoint(-23.5614, -46.6559);
            mapa.getController().setCenter(eu);
            Marker mEu = new Marker(mapa);
            mEu.setPosition(eu);
            mEu.setTitle("Você");
            mEu.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            mEu.setIcon(ContextCompat.getDrawable(this, R.drawable.icone_guia));
            mapa.getOverlays().add(mEu);
            if (loc != null) {
                for (Banco.Lugar l : bd.proximos(loc.getLatitude(), loc.getLongitude(), 1500, 40)) {
                    Marker m = new Marker(mapa);
                    m.setPosition(new GeoPoint(l.lat, l.lon));
                    m.setTitle(l.titulo);
                    m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
                    m.setOnMarkerClickListener((mm, mp) -> {
                        startActivity(LugarActivity.intentPara(this, l.chave, false));
                        return true;
                    });
                    mapa.getOverlays().add(m);
                }
            }
            // Toque no mapa da tela principal: mesma regra do mapa cheio —
            // abre o ponto de interesse daquele ponto imediatamente.
            mapa.getOverlays().add(new org.osmdroid.views.overlay.MapEventsOverlay(
                    new org.osmdroid.events.MapEventsReceiver() {
                        @Override
                        public boolean singleTapConfirmedHelper(GeoPoint p) {
                            escolherPonto(p, loc, bd);
                            return true;
                        }

                        @Override
                        public boolean longPressHelper(GeoPoint p) {
                            escolherPonto(p, loc, bd);
                            return true;
                        }
                    }));
            raiz.addView(mapa, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (int) (360 * getResources().getDisplayMetrics().density)));
            mapa.addMapListener(new org.osmdroid.events.MapListener() {
                @Override
                public boolean onScroll(org.osmdroid.events.ScrollEvent event) {
                    mostrarLugarDoCentro(mapa);
                    return false;
                }

                @Override
                public boolean onZoom(org.osmdroid.events.ZoomEvent event) {
                    mostrarLugarDoCentro(mapa);
                    return false;
                }
            });
            if (loc == null) {
                TextView avisoMapa = new TextView(this);
                avisoMapa.setText("Sem GPS ainda: toque no mapa para escolher um ponto aí.");
                avisoMapa.setTextSize(11f);
                avisoMapa.setTextColor(getColor(R.color.textoSuave));
                raiz.addView(avisoMapa);
            }
        }

        // Por perto
        TextView tPerto = new TextView(this);
        tPerto.setText("Por perto (raio de " + Prefs.textoRaio(prefs.raio()) + ")");
        tPerto.setTextSize(18f);
        tPerto.setTextColor(getColor(R.color.textoClaro));
        tPerto.setPadding(0, pad, 0, 0);
        raiz.addView(tPerto);

        if (loc == null) {
            raiz.addView(cartao("Aguardando o GPS", "Assim que o celular pegar a posição, os lugares com história aparecem aqui.", null));
        } else {
            List<Banco.Lugar> perto = new java.util.ArrayList<>();
            for (Banco.Lugar l : bd.proximos(loc.getLatitude(), loc.getLongitude(), prefs.raio(), 200)) {
                if ("facilidade".equals(l.kind) && !prefs.facilidades()) continue;
                if ("via".equals(l.kind) || "bairro".equals(l.kind) || "cidade".equals(l.kind)) continue;
                perto.add(l);
                if (perto.size() >= 40) break;
            }
            if (perto.isEmpty()) {
                raiz.addView(cartao("Nada catalogado por aqui ainda",
                        "Fique um minuto no mesmo lugar e toque em Atualizar nos Ajustes. A coleta é diferente em cada bairro.", null));
            }
            for (Banco.Lugar l : perto) {
                String texto = ServicoGuia.distTexto(l.metros) + " · "
                        + (l.tipo == null ? "ponto de interesse" : l.tipo)
                        + (Coletor.temSubstancia(l) ? "" : " · preparando a história…");
                raiz.addView(cartao(l.titulo, texto,
                        () -> startActivity(LugarActivity.intentPara(this, l.chave, false))));
            }
        }

        // Favoritos
        List<Banco.Lugar> favs = bd.favoritos();
        if (!favs.isEmpty()) {
            TextView tFav = new TextView(this);
            tFav.setText("Favoritos");
            tFav.setTextSize(18f);
            tFav.setTextColor(getColor(R.color.textoClaro));
            tFav.setPadding(0, pad, 0, 0);
            raiz.addView(tFav);
            for (Banco.Lugar l : favs) {
                raiz.addView(cartao("★ " + l.titulo, l.tipo,
                        () -> startActivity(LugarActivity.intentPara(this, l.chave, false))));
            }
        }

        // Últimos vistos, no rodapé: vale para GPS, busca e mapa, e serve de
        // reserva quando estiver sem internet.
        List<String[]> hist = bd.historico(30);
        if (!hist.isEmpty()) {
            TextView tH = new TextView(this);
            tH.setText("Últimos vistos");
            tH.setTextSize(18f);
            tH.setTextColor(getColor(R.color.textoClaro));
            tH.setPadding(0, pad, 0, 0);
            raiz.addView(tH);
            TextView dicaHist = new TextView(this);
            dicaHist.setText("Tudo o que você abriu fica guardado — funciona sem internet.");
            dicaHist.setTextSize(11f);
            dicaHist.setTextColor(getColor(R.color.textoSuave));
            raiz.addView(dicaHist);
            int n = 0;
            for (String[] x : hist) {
                if (x[2] == null) continue;
                if (n++ >= 8) break;
                raiz.addView(cartao(x[2], quando(Long.parseLong(x[1])), () -> {
                    Intent i = LugarActivity.intentPara(this, x[0], false);
                    i.putExtra("auto", false);
                    startActivity(i);
                }));
            }
        }

        // Arrastar para baixo atualiza os lugares por perto agora
        // Arrastar para atualizar SÓ quando o conteúdo já está no topo (como nas
        // redes sociais). O SwipeRefreshLayout do Android já faz isso: ele só
        // dispara quando a rolagem está em 0; no meio da lista o gesto rola.
        androidx.swiperefreshlayout.widget.SwipeRefreshLayout sw =
                new androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this);
        sw.addView(sv);
        sw.setOnRefreshListener(() -> {
            Location l = minhaPosicao();
            if (l == null) {
                sw.setRefreshing(false);
                Toast.makeText(this, "Ainda sem posição do GPS.", Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this, "Atualizando os lugares por perto…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                Varredura.rodar(this, l);
                h.post(() -> {
                    sw.setRefreshing(false);
                    montar();
                    Toast.makeText(this, "Atualizado.", Toast.LENGTH_SHORT).show();
                });
            }, "atualizar-arrasto").start();
        });
        setContentView(sw);
    }

    /**
     * Campo no topo: mostra o lugar que está sendo exibido (rua, bairro ou
     * cidade). Se editar e apertar Enter, pesquisa o nome digitado — serve
     * também para testar qualquer lugar.
     */
    private View campoTopo() {
        LinearLayout topo = new LinearLayout(this);
        topo.setOrientation(LinearLayout.HORIZONTAL);
        int pad = (int) (8 * getResources().getDisplayMetrics().density);
        topo.setPadding(0, pad, 0, pad);

        EditText campo = new EditText(this);
        campo.setSingleLine(true);
        campo.setTextSize(16f);
        campo.setTextColor(getColor(R.color.textoClaro));
        campo.setBackgroundColor(getColor(R.color.fundoCartao));
        campo.setPadding(pad, pad, pad, pad);
        campo.setHint("Rua, bairro, cidade ou país");
        campo.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        campoAtual = campo;
        campo.setText(editandoCampo ? rascunhoNome : nomeNoTopo());
        campo.setOnFocusChangeListener((v, foco) -> {
            editandoCampo = foco;
            if (!foco) {
                rascunhoNome = campo.getText().toString();
            }
        });
        campo.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                rascunhoNome = s.toString();
            }
        });
        campo.setOnEditorActionListener((v, acao, evento) -> {
            boolean enter = acao == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    || acao == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    || (evento != null && evento.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER);
            if (enter) {
                editandoCampo = false;
                pesquisarNome(rascunhoNome);
                return true;
            }
            return false;
        });
        topo.addView(campo, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button ir = new Button(this);
        ir.setText("Ir");
        ir.setOnClickListener(v -> {
            editandoCampo = false;
            pesquisarNome(campo.getText().toString());
        });
        topo.addView(ir);

        // Segunda linha do topo: os atalhos dos pontos de interesse, em ícones
        // (ocupa pouco espaço e cabe o resto da aba ao lado).
        LinearLayout atalhos = new LinearLayout(this);
        atalhos.setOrientation(LinearLayout.HORIZONTAL);
        atalhos.setPadding(0, 0, 0, pad);

        atalhos.addView(botaoLigaDesliga());
        atalhos.addView(botaoFacilidades());
        atalhos.addView(icone("📍", "Por perto", () -> {
            telaMapa = false;
            montar();
            Toast.makeText(this, "Lugares por perto logo abaixo.", Toast.LENGTH_SHORT).show();
        }));
        atalhos.addView(icone("🗺", "Mapa", this::abrirMapaCheio));
        atalhos.addView(icone("★", "Favoritos", this::mostrarFavoritos));
        atalhos.addView(icone("🕘", "Vistos", this::mostrarHoje));
        atalhos.addView(icone("🔎", "Fontes", this::mostrarFontesInfo));
        atalhos.addView(icone("⚙", "Ajustes", this::abrirAjustes));

        LinearLayout bloco = new LinearLayout(this);
        bloco.setOrientation(LinearLayout.VERTICAL);
        bloco.addView(topo);
        bloco.addView(atalhos);
        return bloco;
    }

    /**
     * Mapa em tela cheia: mantém só os atalhos do topo e o menu do Android
     * embaixo; o mapa ocupa tudo o que sobra. Tocar em qualquer ponto escolhe
     * o lugar daquele lugar (ponto de interesse mais próximo daquele toque).
     */
    private void abrirMapaCheio() {
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(getColor(R.color.fundoEscuro));
        int pad = (int) (8 * getResources().getDisplayMetrics().density);
        raiz.setPadding(pad, pad, pad, 0);

        // Topo enxuto: voltar + versão
        LinearLayout topo = new LinearLayout(this);
        topo.setOrientation(LinearLayout.HORIZONTAL);
        topo.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button voltar = new Button(this);
        voltar.setText("‹ Voltar");
        voltar.setOnClickListener(v -> montar());
        topo.addView(voltar);
        TextView titulo = new TextView(this);
        titulo.setText("  Mapa · toque em qualquer ponto");
        titulo.setTextSize(14f);
        titulo.setTextColor(getColor(R.color.textoSuave));
        topo.addView(titulo);
        TextView versao = new TextView(this);
        versao.setText("  " + Prefs.versao(this));
        versao.setTextSize(11f);
        versao.setTextColor(getColor(R.color.dourado));
        topo.addView(versao);
        raiz.addView(topo);

        MapView mapa = new MapView(this);
        mapa.setTileSource(TileSourceFactory.MAPNIK);
        mapa.setMultiTouchControls(true);
        Location loc = minhaPosicao();
        GeoPoint eu = loc != null ? new GeoPoint(loc.getLatitude(), loc.getLongitude())
                : new GeoPoint(-23.5614, -46.6559);
        mapa.getController().setZoom(loc != null ? 16.0 : 13.0);
        mapa.getController().setCenter(eu);
        Marker mEu = new Marker(mapa);
        mEu.setPosition(eu);
        mEu.setTitle("Você");
        mEu.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        mapa.getOverlays().add(mEu);

        Banco bd = Banco.de(this);
        if (loc != null) {
            for (Banco.Lugar l : bd.proximos(loc.getLatitude(), loc.getLongitude(), prefs.raio(), 120)) {
                if ("facilidade".equals(l.kind) && !prefs.facilidades()) continue;
                Marker m = new Marker(mapa);
                m.setPosition(new GeoPoint(l.lat, l.lon));
                m.setTitle(l.titulo);
                m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
                m.setOnMarkerClickListener((mm, mp) -> {
                    startActivity(LugarActivity.intentPara(this, l.chave, false));
                    return true;
                });
                mapa.getOverlays().add(m);
            }
        }

        // Tocar em qualquer lugar do mapa: procura o ponto de interesse mais perto,
        // ou usa a minha localização se não houver nada.
        mapa.getOverlays().add(new org.osmdroid.views.overlay.MapEventsOverlay(
                new org.osmdroid.events.MapEventsReceiver() {
                    @Override
                    public boolean singleTapConfirmedHelper(GeoPoint p) {
                        escolherPonto(p, loc, bd);
                        return true;
                    }

                    @Override
                    public boolean longPressHelper(GeoPoint p) {
                        escolherPonto(p, loc, bd);
                        return true;
                    }
                }));

        raiz.addView(mapa, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Rodapé: a distância do raio atual, em botão grande
        Button raio = new Button(this);
        raio.setText("Raio: " + Prefs.textoRaio(prefs.raio()) + " · toque para trocar");
        raio.setOnClickListener(v -> escolherNumero("Raio do aviso", prefs.raio(), Prefs.RAIOS, r -> {
            prefs.setRaio(r);
            abrirMapaCheio();
        }));
        raiz.addView(raio);

        setContentView(raiz);
    }

    /** Topo enquanto o mapa é arrastado: prévia do lugar que está no centro. */
    private void mostrarLugarDoCentro(MapView mapa) {
        try {
            GeoPoint c = (GeoPoint) mapa.getMapCenter();
            rascunhoNome = nomeProvisorio(c.getLatitude(), c.getLongitude());
            EditText campo = campoAtual;
            if (campo != null) {
                campo.setText(rascunhoNome);
            }
        } catch (Exception e) {
            Log.d("centro do mapa: " + e);
        }
    }

    /** Nome do lugar sem internet: bairro/cidade já guardados. */
    private String nomeProvisorio(double lat, double lon) {
        Banco bd = Banco.de(this);
        String bairro = null, cidade = null;
        for (Banco.Lugar l : bd.proximos(lat, lon, 50000, 200)) {
            if ("cidade".equals(l.kind) && cidade == null) cidade = l.titulo;
            if ("bairro".equals(l.kind) && bairro == null) bairro = Fontes.limparNome(l.titulo);
        }
        if (bairro != null && cidade != null) return bairro + ", " + cidade;
        if (bairro != null) return bairro;
        if (cidade != null) return cidade;
        return String.format(java.util.Locale.US, "%.4f, %.4f", lat, lon);
    }

    /** Toque no mapa: abre o ponto de interesse mais próximo dali. */
    private void escolherPonto(GeoPoint p, Location eu, Banco bd) {
        Banco.Lugar achado = null;
        for (Banco.Lugar l : bd.proximos(p.getLatitude(), p.getLongitude(), 500, 20)) {
            if (Coletor.temSubstancia(l)) {
                achado = l;
                break;
            }
        }
        if (achado == null) {
            for (Banco.Lugar l : bd.proximos(p.getLatitude(), p.getLongitude(), 2000, 20)) {
                achado = l;
                break;
            }
        }
        if (achado == null && eu != null) {
            achado = lugarOndeEstou(eu);
        }
        Toast.makeText(this, "🔎 Pesquisando este ponto…", Toast.LENGTH_SHORT).show();
        if (achado != null) {
            startActivity(LugarActivity.intentPara(this, achado.chave, false));
        } else {
            // A tela do lugar cria o ponto naquela coordenada e pesquisa em segundo plano
            startActivity(LugarActivity.intentParaCoordenada(this, p.getLatitude(), p.getLongitude()));
        }
    }

    /**
     * Botão "Facilidades": restaurante, posto de combustível, farmácia e mercado.
     * Desligado por padrão (o foco é o guia histórico). Quando ligado, esses
     * lugares aparecem no mapa e podem ser abertos com um toque — mas não
     * entram nos avisos nem nos cards de fatos.
     */
    private View botaoFacilidades() {
        final boolean ligado = prefs.facilidades();
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(android.view.Gravity.CENTER);
        int pad = (int) (8 * getResources().getDisplayMetrics().density);
        item.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable fundo = new android.graphics.drawable.GradientDrawable();
        fundo.setCornerRadius(14 * getResources().getDisplayMetrics().density);
        fundo.setColor(ligado ? getColor(R.color.dourado) : getColor(R.color.fundoCartao));
        item.setBackground(fundo);
        TextView e = new TextView(this);
        e.setText("\uD83D\uDED2");
        e.setTextSize(20f);
        e.setGravity(android.view.Gravity.CENTER);
        item.addView(e);
        TextView n = new TextView(this);
        n.setText(ligado ? "Facilidades ON" : "Facilidades");
        n.setTextSize(11f);
        n.setTextColor(ligado ? getColor(R.color.fundoEscuro) : getColor(R.color.textoSuave));
        n.setTypeface(null, android.graphics.Typeface.BOLD);
        n.setGravity(android.view.Gravity.CENTER);
        item.addView(n);
        item.setClickable(true);
        item.setOnClickListener(v -> {
            prefs.setFacilidades(!prefs.facilidades());
            Toast.makeText(this, prefs.facilidades()
                    ? "Facilidades ligadas: restaurantes, postos, farmácias e mercados no mapa."
                    : "Facilidades desligadas: só o histórico.", Toast.LENGTH_SHORT).show();
            montar();
        });
        return item;
    }

    /**
     * A primeira opção do topo: liga e desliga o GPS e todo o consumo do app.
     * Bem evidente: LIGADO fica verde ("Ligado"), DESLIGADO fica vermelho
     * ("Desligado"), em botão do tamanho dos outros atalhos.
     */
    private View botaoLigaDesliga() {
        final boolean ligado = prefs.guiaLigado() && ServicoGuia.estaRodando();
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(android.view.Gravity.CENTER);
        int pad = (int) (8 * getResources().getDisplayMetrics().density);
        item.setPadding(pad, pad, pad, pad);

        // Fundo colorido compacto, para o estado saltar aos olhos
        android.graphics.drawable.GradientDrawable fundo = new android.graphics.drawable.GradientDrawable();
        fundo.setCornerRadius(14 * getResources().getDisplayMetrics().density);
        fundo.setColor(ligado ? getColor(R.color.verdeOk) : getColor(R.color.vermelho));
        item.setBackground(fundo);

        TextView e = new TextView(this);
        e.setText(ligado ? "⏹" : "▶");
        e.setTextSize(22f);
        e.setTextColor(getColor(R.color.textoClaro));
        e.setGravity(android.view.Gravity.CENTER);
        item.addView(e);

        TextView n = new TextView(this);
        n.setText(ligado ? "Ligado" : "Desligado");
        n.setTextSize(12f);
        n.setTextColor(getColor(R.color.textoClaro));
        n.setTypeface(null, android.graphics.Typeface.BOLD);
        n.setGravity(android.view.Gravity.CENTER);
        item.addView(n);

        item.setClickable(true);
        item.setOnClickListener(v -> {
            if (prefs.guiaLigado() && ServicoGuia.estaRodando()) {
                prefs.setGuiaLigado(false);
                prefs.setSegundoPlano(false);
                ServicoGuia.parar(this);
                Toast.makeText(this, "Desligado: GPS parado, sem consumo em segundo plano.",
                        Toast.LENGTH_LONG).show();
            } else {
                prefs.setGuiaLigado(true);
                prefs.setSegundoPlano(true);
                ServicoGuia.iniciar(this);
                Toast.makeText(this, "Ligado: guiando e preparando a história por perto.",
                        Toast.LENGTH_LONG).show();
            }
            montar();
        });
        return item;
    }

    /** Atalho em ícone, com o nome pequeno embaixo. */
    private View icone(String emoji, String nome, Runnable aoTocar) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(android.view.Gravity.CENTER);
        item.setPadding((int) (8 * getResources().getDisplayMetrics().density), 6, 8, 6);
        TextView e = new TextView(this);
        e.setText(emoji);
        e.setTextSize(23f);
        e.setGravity(android.view.Gravity.CENTER);
        TextView n = new TextView(this);
        n.setText(nome);
        n.setTextSize(11f);
        n.setTextColor(getColor(R.color.textoSuave));
        n.setGravity(android.view.Gravity.CENTER);
        item.addView(e);
        item.addView(n);
        item.setClickable(true);
        item.setBackgroundResource(android.R.drawable.list_selector_background);
        item.setOnClickListener(v -> aoTocar.run());
        return item;
    }

    private void mostrarFavoritos() {
        java.util.List<Banco.Lugar> favs = Banco.de(this).favoritos();
        if (favs.isEmpty()) {
            Toast.makeText(this, "Nenhum favorito ainda. Abra um lugar e toque em Salvar.", Toast.LENGTH_LONG).show();
            return;
        }
        String[] nomes = new String[favs.size()];
        for (int i = 0; i < favs.size(); i++) nomes[i] = favs.get(i).titulo;
        new AlertDialog.Builder(this)
                .setTitle("Favoritos")
                .setItems(nomes, (d, w) -> startActivity(LugarActivity.intentPara(this, favs.get(w).chave, false)))
                .show();
    }

    private void mostrarHoje() {
        java.util.List<String[]> hist = Banco.de(this).historico(20);
        if (hist.isEmpty()) {
            Toast.makeText(this, "Nenhum lugar visitado hoje ainda.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] nomes = new String[hist.size()];
        for (int i = 0; i < hist.size(); i++) nomes[i] = hist.get(i)[2] == null ? "?" : hist.get(i)[2];
        new AlertDialog.Builder(this)
                .setTitle("Últimos vistos")
                .setItems(nomes, (d, w) -> {
                    Intent i = LugarActivity.intentPara(this, hist.get(w)[0], false);
                    i.putExtra("auto", false);
                    startActivity(i);
                })
                .show();
    }

    /** Check list: escolhe quais fontes o app usa. */
    private void mostrarFontesInfo() {
        final String[] nomes = Prefs.FONTES;
        boolean[] marcadas = new boolean[nomes.length];
        for (int i = 0; i < nomes.length; i++) marcadas[i] = prefs.fonteLigada(nomes[i]);
        new AlertDialog.Builder(this)
                .setTitle("Fontes em uso")
                .setMultiChoiceItems(nomes, marcadas, (d, w, checado) -> {
                    prefs.setFonteLigada(nomes[w], checado);
                    if (!prefs.semFonteNenhuma()) {
                        limparCoisasFonte(nomes[w]);
                    }
                })
                .setPositiveButton("Pronto", (d, w) -> {
                    Toast.makeText(this, "Vale para as próximas preparações.", Toast.LENGTH_SHORT).show();
                    montar();
                })
                .setNegativeButton("Cancelar", null)
                .show();
        // Chaves das fontes abertas (grátis, mas com cadastro)
        new AlertDialog.Builder(this)
                .setTitle("Chaves das fontes abertas")
                .setMessage("OpenTripMap e GeoNames são grátis, mas pedem um cadastro para gerar a chave/usuário.")
                .setPositiveButton("Configurar", (d, w) -> configurarChavesFontes())
                .setNegativeButton("Depois", null)
                .show();
    }

    /** Cadastro da chave do OpenTripMap e do usuário do GeoNames. */
    private void configurarChavesFontes() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        ll.setPadding(pad, pad, pad, pad);
        EditText otm = new EditText(this);
        otm.setHint("Chave da OpenTripMap");
        otm.setText(prefs.chaveOpenTripMap());
        ll.addView(otm);
        EditText geo = new EditText(this);
        geo.setHint("Usuário do GeoNames");
        geo.setText(prefs.usuarioGeoNames());
        ll.addView(geo);
        new AlertDialog.Builder(this)
                .setTitle("Fontes abertas")
                .setView(ll)
                .setPositiveButton("Salvar", (d, w) -> {
                    prefs.setChaveOpenTripMap(otm.getText().toString());
                    prefs.setUsuarioGeoNames(geo.getText().toString());
                    Toast.makeText(this, "Chaves salvas.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Ao desligar uma fonte, tira da tela o que veio dela. */
    private void limparCoisasFonte(String fonte) {
        Banco bd = Banco.de(this);
        if ("Wikipédia".equals(fonte)) {
            bd.limparCampo("historia");
            bd.limparCampo("resumo");
        } else if ("Wikidata".equals(fonte)) {
            bd.limparCampo("fatos");
        } else if ("Wikimedia Commons".equals(fonte)) {
            bd.limparCampo("foto");
            bd.limparCampo("fotos");
        } else if ("IBGE".equals(fonte)) {
            bd.limparCampo("ibge");
        }
    }

    /** Nome do lugar que está sendo mostrado: rua atual, senão bairro/cidade. */
    private String nomeNoTopo() {
        if (rascunhoNome != null && !rascunhoNome.isEmpty() && editandoCampo) return rascunhoNome;
        Banco bd = Banco.de(this);
        Banco.Lugar aberto = bd.porChave(prefs.chaveLugarAberto());
        Location loc = minhaPosicao();
        if (loc != null) {
            // rua mais próxima com história no raio
            for (Banco.Lugar l : bd.proximos(loc.getLatitude(), loc.getLongitude(), prefs.raio(), 30)) {
                if (!Coletor.temSubstancia(l)) continue;
                if ("via".equals(l.kind) || "praca".equals(l.kind)) return l.titulo;
                break;
            }
            String onde = ondeEstou(loc);
            if (onde != null && !onde.isEmpty()) return onde;
        }
        if (aberto != null) return aberto.titulo;
        return rascunhoNome == null ? "" : rascunhoNome;
    }

    /** Pesquisa o nome digitado no topo (funciona como teste de qualquer lugar). */
    private void pesquisarNome(String nome) {
        final String termo = nome == null ? "" : nome.trim();
        if (termo.isEmpty()) return;
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        View foco = getCurrentFocus();
        if (imm != null && foco != null) imm.hideSoftInputFromWindow(foco.getWindowToken(), 0);
        Toast.makeText(this, "Pesquisando " + termo + "…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Banco bd = Banco.de(this);
            Banco.Lugar achado = null;
            for (Banco.Lugar l : bd.busca(termo, 8)) {
                if (l.titulo.trim().equalsIgnoreCase(termo)) {
                    achado = l;
                    break;
                }
            }
            if (achado == null) {
                List<Banco.Lugar> cand = bd.busca(termo, 1);
                if (!cand.isEmpty()) achado = cand.get(0);
            }
            Fontes.Artigo art = null;
            if (achado == null) {
                String titulo = termo;
                Fontes.Disp d = Fontes.wikipediaPorTitulo(termo, 0, 0, "atracao");
                if (d != null) titulo = d.name;
                art = Fontes.artigo(titulo);
                if (art.resumo == null || art.resumo.isEmpty()) art = Fontes.artigo(termo);
                if (art.resumo != null && !art.resumo.isEmpty()) {
                    achado = LugarActivity.montarLugarManual(bd, art.titulo, 0, 0, "wiki");
                    String qid = Fontes.qidPorTitulo(art.titulo);
                    if (qid != null) bd.atualizarCampo(achado.chave, "wikidata", qid);
                }
            }
            if (achado == null) {
                double[] pos = nominatim(termo);
                if (pos != null) {
                    achado = LugarActivity.montarLugarManual(bd, termo, pos[0], pos[1], "atracao");
                    String qid = Fontes.qidPorTitulo(termo);
                    if (qid != null) bd.atualizarCampo(achado.chave, "wikidata", qid);
                }
            }
            final Banco.Lugar fim = achado;
            h.post(() -> {
                if (fim == null) {
                    Toast.makeText(this, "Não encontrei \"" + termo + "\".", Toast.LENGTH_LONG).show();
                    montar();
                } else {
                    startActivity(LugarActivity.intentPara(this, fim.chave, false));
                }
            });
        }, "pesquisa-nome").start();
    }

    private double[] nominatim(String termo) {
        try {
            String url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&q="
                    + Fontes.urlEncode(termo);
            org.json.JSONArray arr = new org.json.JSONArray(Fontes.httpTexto(url));
            if (arr.length() > 0) {
                org.json.JSONObject o = arr.getJSONObject(0);
                return new double[]{o.getDouble("lat"), o.getDouble("lon")};
            }
        } catch (Exception e) {
            Log.d("nominatim: " + e);
        }
        return null;
    }

    /** Lugar mais próximo com história (para o "Você está em" ficar clicável). */
    private Banco.Lugar lugarOndeEstou(Location loc) {
        Banco bd = Banco.de(this);
        for (Banco.Lugar l : bd.proximos(loc.getLatitude(), loc.getLongitude(), 500, 20)) {
            if (Coletor.temSubstancia(l) && !"cidade".equals(l.kind)) return l;
        }
        return null;
    }

    /** Toque em "Você está em": abre o lugar mais próximo, ou busca o nome dito. */
    private void abrirOndeEstou(Location loc, String onde) {
        Banco.Lugar l = lugarOndeEstou(loc);
        if (l != null) {
            startActivity(LugarActivity.intentPara(this, l.chave, false));
            return;
        }
        // Sem lugar guardado: pesquisa pelo nome do bairro/cidade que está na tela
        String nome = onde;
        int virgula = nome.indexOf(',');
        if (virgula > 0) nome = nome.substring(0, virgula);
        if (nome != null && !nome.trim().isEmpty()) pesquisarNome(nome.trim());
    }

    /** Onde estou: nome do bairro e cidade guardados da última varredura. */
    private String ondeEstou(Location loc) {
        Banco bd = Banco.de(this);
        List<Banco.Lugar> perto = bd.proximos(loc.getLatitude(), loc.getLongitude(), 3000, 200);
        String bairro = null, cidade = null;
        for (Banco.Lugar l : perto) {
            if ("cidade".equals(l.kind) && cidade == null) cidade = l.titulo;
            if ("bairro".equals(l.kind) && bairro == null && l.metros < 3000) bairro = l.titulo;
        }
        if (bairro != null && cidade != null) return bairro.replace("Bairro ", "") + ", " + cidade;
        if (bairro != null) return bairro.replace("Bairro ", "");
        if (cidade != null) return cidade;
        return String.format(java.util.Locale.US, "%.4f, %.4f", loc.getLatitude(), loc.getLongitude());
    }

    private static String quando(long t) {
        if (t <= 0) return "nunca";
        long min = (System.currentTimeMillis() - t) / 60000;
        if (min < 1) return "agora";
        if (min < 60) return "há " + min + " min";
        return "há " + (min / 60) + " h";
    }

    /** ------------------------------------------------------------------ */
    /** Ajustes ------------------------------------------------------------ */
    /** ------------------------------------------------------------------ */

    private void abrirAjustes() {
        ScrollView sv = new ScrollView(this);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        ll.setPadding(pad, pad, pad, pad);
        sv.addView(ll);

        TextView t = new TextView(this);
        t.setText("Ajustes");
        t.setTextSize(24f);
        t.setTextColor(getColor(R.color.textoClaro));
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        ll.addView(t);

        // --- Processamento ---
        TextView tModo = new TextView(this);
        tModo.setText("Como preparar a informação");
        tModo.setTextSize(18f);
        tModo.setTextColor(getColor(R.color.dourado));
        tModo.setPadding(0, pad, 0, 0);
        ll.addView(tModo);

        for (int m = 0; m <= 2; m++) {
            final int modo = m;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setPadding(0, pad / 2, 0, pad / 2);
            TextView marca = new TextView(this);
            marca.setText(prefs.modo() == m ? "◉ " : "○ ");
            marca.setTextSize(20f);
            marca.setTextColor(getColor(R.color.dourado));
            item.addView(marca);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView nome = new TextView(this);
            nome.setText(Prefs.nomeModo(m));
            nome.setTextSize(16f);
            nome.setTextColor(getColor(R.color.textoClaro));
            TextView desc = new TextView(this);
            desc.setText(Prefs.descricaoModo(m));
            desc.setTextSize(12f);
            desc.setTextColor(getColor(R.color.textoSuave));
            col.addView(nome);
            col.addView(desc);
            item.addView(col);
            item.setClickable(true);
            item.setOnClickListener(v -> {
                prefs.setModo(modo);
                abrirAjustes();
            });
            ll.addView(item);
        }

        // --- Chave de IA ---
        TextView tIA = new TextView(this);
        tIA.setText("Assistente de IA (opcional)");
        tIA.setTextSize(18f);
        tIA.setTextColor(getColor(R.color.dourado));
        tIA.setPadding(0, pad, 0, 0);
        ll.addView(tIA);

        TextView estadoIA = new TextView(this);
        estadoIA.setText(prefs.temChaveIA()
                ? "Chave cadastrada: ••••••" + fim(prefs.chaveIA()) + " · modelo " + prefs.modeloIA()
                : "Sem chave: o app funciona só com a Wikipédia.");
        estadoIA.setTextColor(getColor(R.color.textoSuave));
        ll.addView(estadoIA);

        LinearLayout linhaIA = new LinearLayout(this);
        Button definir = new Button(this);
        definir.setText(prefs.temChaveIA() ? "Trocar chave" : "Cadastrar chave");
        definir.setOnClickListener(v -> pedirChave());
        linhaIA.addView(definir);
        if (prefs.temChaveIA()) {
            Button remover = new Button(this);
            remover.setText("Remover");
            remover.setOnClickListener(v -> {
                prefs.setChaveIA(null);
                abrirAjustes();
            });
            linhaIA.addView(remover);
        }
        ll.addView(linhaIA);

        if (prefs.temChaveIA()) {
            Button testar = new Button(this);
            testar.setText("Testar conexão com a IA");
            testar.setOnClickListener(v -> {
                testar.setEnabled(false);
                testar.setText("Testando…");
                new Thread(() -> {
                    String erro = Assistente.testar(prefs);
                    h.post(() -> {
                        testar.setEnabled(true);
                        testar.setText("Testar conexão com a IA");
                        Toast.makeText(this, erro == null ? "IA funcionando!" : erro, Toast.LENGTH_LONG).show();
                    });
                }, "teste-ia").start();
            });
            ll.addView(testar);
        }

        TextView nota = new TextView(this);
        nota.setText("A chave fica guardada só neste celular, criptografada. O aplicativo funciona normalmente sem ela.");
        nota.setTextSize(12f);
        nota.setTextColor(getColor(R.color.textoSuave));
        ll.addView(nota);

        // --- Raio e tolerância ---
        TextView tRaio = new TextView(this);
        tRaio.setText("Raio e tolerância");
        tRaio.setTextSize(18f);
        tRaio.setTextColor(getColor(R.color.dourado));
        tRaio.setPadding(0, pad, 0, 0);
        ll.addView(tRaio);

        Button raioB = new Button(this);
        raioB.setText("Avisar dentro de " + Prefs.textoRaio(prefs.raio()));
        raioB.setOnClickListener(v -> escolherNumero("Raio do aviso", prefs.raio(),
                Prefs.RAIOS, r -> {
                    prefs.setRaio(r);
                    abrirAjustes();
                }));
        ll.addView(raioB);

        Button tolB = new Button(this);
        tolB.setText("Tolerância para bairros: " + Prefs.textoRaio(prefs.tolerancia()));
        tolB.setOnClickListener(v -> escolherNumero("Tolerância para bairro e cidade", prefs.tolerancia(),
                new int[]{1000, 3000, 5000, 10000, 20000, 30000, 50000, 100000}, r -> {
                    prefs.setTolerancia(r);
                    abrirAjustes();
                }));
        ll.addView(tolB);

        TextView notaRaio = new TextView(this);
        notaRaio.setText("A tolerância vale para bairro e cidade: eles avisam mais cedo, enquanto pontos e ruas usam o raio.");
        notaRaio.setTextSize(12f);
        notaRaio.setTextColor(getColor(R.color.textoSuave));
        ll.addView(notaRaio);

        // --- Avisos ---
        TextView tAv = new TextView(this);
        tAv.setText("Avisos");
        tAv.setTextSize(18f);
        tAv.setTextColor(getColor(R.color.dourado));
        tAv.setPadding(0, pad, 0, 0);
        ll.addView(tAv);

        Button tela = new Button(this);
        tela.setText("Abrir a tela cheia sozinha: " + (prefs.avisoDeTela() ? "sim" : "não"));
        tela.setOnClickListener(v -> {
            prefs.setAvisoDeTela(!prefs.avisoDeTela());
            abrirAjustes();
        });
        ll.addView(tela);

        // --- Ações ---
        TextView tAc = new TextView(this);
        tAc.setText("Ações");
        tAc.setTextSize(18f);
        tAc.setTextColor(getColor(R.color.dourado));
        tAc.setPadding(0, pad, 0, 0);
        ll.addView(tAc);

        Button atualizar = new Button(this);
        atualizar.setText("Atualizar os lugares por perto agora");
        atualizar.setOnClickListener(v -> {
            Location l = minhaPosicao();
            if (l == null) {
                Toast.makeText(this, "Ainda sem posição do GPS.", Toast.LENGTH_SHORT).show();
                return;
            }
            atualizar.setEnabled(false);
            atualizar.setText("Preparando…");
            new Thread(() -> {
                Varredura.rodar(this, l);
                h.post(() -> {
                    montar();
                });
            }, "atualizar").start();
        });
        ll.addView(atualizar);

        Button limpar = new Button(this);
        limpar.setText("Zerar os avisos (voltar a avisar lugares já vistos)");
        limpar.setOnClickListener(v -> {
            prefs.limparVisitados();
            Toast.makeText(this, "Pronto. Os lugares voltam a ser avisados.", Toast.LENGTH_SHORT).show();
        });
        ll.addView(limpar);

        TextView versao = new TextView(this);
        versao.setText("Guia Turístico " + Prefs.versao(this));
        versao.setTextSize(12f);
        versao.setTextColor(getColor(R.color.textoSuave));
        versao.setPadding(0, pad, 0, 0);
        ll.addView(versao);

        new AlertDialog.Builder(this)
                .setView(sv)
                .setNegativeButton("Fechar", (d, w) -> montar())
                .setOnDismissListener(d -> montar())
                .show();
    }

    private interface Escolha { void um(int v); }

    private void escolherNumero(String titulo, int atual, int[] opcoes, Escolha aoEscolher) {
        String[] nomes = new String[opcoes.length];
        for (int i = 0; i < opcoes.length; i++) {
            nomes[i] = Prefs.textoRaio(opcoes[i]) + (opcoes[i] == atual ? "  (atual)" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle(titulo)
                .setItems(nomes, (d, w) -> aoEscolher.um(opcoes[w]))
                .show();
    }

    private static String fim(String s) {
        if (s == null || s.length() < 4) return "";
        return s.substring(s.length() - 4);
    }

    private void pedirChave() {
        EditText e = new EditText(this);
        e.setHint("sk-…");
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("Chave da IA")
                .setMessage("Cole a chave da API (DeepSeek). Ela fica só neste celular.")
                .setView(e)
                .setPositiveButton("Salvar", (d, w) -> {
                    prefs.setChaveIA(e.getText().toString());
                    if (prefs.modo() == Prefs.MODO_CONVENCIONAL) prefs.setModo(Prefs.MODO_INTELIGENTE);
                    abrirAjustes();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

}
