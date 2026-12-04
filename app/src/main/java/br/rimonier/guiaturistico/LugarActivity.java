package br.rimonier.guiaturistico;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A tela cheia do lugar.
 *
 * No topo fica o campo com o nome do lugar que está sendo mostrado. Dá para
 * editar o nome (rua, bairro, cidade ou país) e apertar Enter: o app pesquisa
 * de novo esse nome — serve também para testar qualquer lugar do mundo.
 *
 * O conteúdo já vem do banco local e aparece na hora; o que faltar é
 * completado em segundo plano.
 */
public class LugarActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());
    private Banco.Lugar lugar;
    private int modo;
    private MapView mapa;
    private boolean carregando;
    private boolean completoPedido;
    private boolean mostrarTudo;
    /** true = esta tela foi escolhida pelo usuário e não deve ser trocada pelo GPS. */
    private boolean fixo;

    private final BroadcastReceiver receptor = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            // Se o usuário escolheu um ponto (mapa, busca, "por perto"), o GPS
            // NÃO troca a tela por baixo dele. Só volta no botão "Voltar ao GPS".
            if (fixo) {
                mostrarFaixa("📌 Ponto escolhido por você · toque em 'Voltar ao GPS' para acompanhar o GPS");
                return;
            }
            String chave = Prefs.de(LugarActivity.this).chaveLugarAberto();
            if (chave != null && (lugar == null || !chave.equals(lugar.chave))) {
                carregarAutomatico(chave);
            }
        }
    };

    /** Carrega um lugar vindo do GPS (tela passa a acompanhar o GPS). */
    private void carregarAutomatico(String chave) {
        Banco bd = Banco.de(this);
        Banco.Lugar novo = bd.porChave(chave);
        if (novo == null) return;
        lugar = novo;
        fixo = false;
        completoPedido = true;
        Prefs.de(this).setLugarAberto(novo.chave);
        bd.registrarHistorico(novo.chave);
        desenhar();
        completar();
    }

    /** Abre a tela já procurando o lugar de uma coordenada (toque no mapa). */
    static Intent intentParaCoordenada(Context c, double lat, double lon) {
        Intent i = new Intent(c, LugarActivity.class);
        i.putExtra("lat", lat);
        i.putExtra("lon", lon);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return i;
    }

    static Intent intentPara(Context c, String chave, boolean telaCheia) {
        Intent i = new Intent(c, LugarActivity.class);
        i.putExtra("chave", chave);
        i.putExtra("auto", telaCheia);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return i;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Configuration.getInstance().setUserAgentValue(getPackageName());
        if (getIntent().hasExtra("lat") && getIntent().getDoubleExtra("lat", 0) != 0) {
            // Toque no mapa: mostra o ponto na hora (sem esperar pesquisa) e
            // já dispara a descoberta do lugar ali em segundo plano.
            mostrarPontoRapido(getIntent().getDoubleExtra("lat", 0), getIntent().getDoubleExtra("lon", 0));
        } else {
            carregar(getIntent().getStringExtra("chave"));
        }
        IntentFilter f = new IntentFilter("br.rimonier.guiaturistico.LUGAR");
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receptor, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receptor, f);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        carregar(intent.getStringExtra("chave"));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(receptor);
        } catch (Exception ignored) {
        }
        if (mapa != null) mapa.onDetach();
    }

    private void carregar(String chave) {
        Banco bd = Banco.de(this);
        lugar = bd.porChave(chave);
        modo = Prefs.de(this).modo();
        if (lugar == null) {
            Toast.makeText(this, "Lugar não encontrado no banco local.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        // O ponto que o usuário escolheu fica na tela até ele mandar voltar ao GPS
        fixo = !getIntent().getBooleanExtra("auto", false);
        Prefs.de(this).setLugarAberto(lugar.chave);
        // Reserva offline: o que foi aberto entra em "últimos vistos"
        bd.registrarHistorico(lugar.chave);
        desenhar();
        // A história completa já começa a ser baixada sozinha: quem abriu vê os
        // fatos na hora e o resto logo depois, sem precisar tocar em nada.
        completoPedido = true;
        completar();
    }

    /** Preenche o que falta em segundo plano e redesenha. */
    private void completar() {
        if (carregando) return;
        final Prefs prefs = Prefs.de(this);
        carregando = true;
        new Thread(() -> {
            Banco.Lugar atual;
            try {
                Varredura.completar(this, lugar);
                atual = Banco.de(this).porChave(lugar.chave);
            } catch (Exception e) {
                Log.d("completar tela: " + e);
                return;
            }
            if (atual == null) return;
            boolean faltaAula = prefs.modo() != Prefs.MODO_CONVENCIONAL && prefs.temChaveIA()
                    && (atual.aula == null || atual.modoAula < prefs.modo());
            if (faltaAula) {
                String aula = Assistente.gerar(prefs, atual, null, null, prefs.modo());
                if (aula != null) {
                    Banco.de(this).marcarAula(atual.chave, aula, prefs.modo());
                    atual = Banco.de(this).porChave(atual.chave);
                }
            }
            final Banco.Lugar fim = atual;
            h.post(() -> {
                carregando = false;
                lugar = fim;
                modo = prefs.modo();
                desenhar();
                baixarFoto();
            });
        }, "lugar").start();
    }

    private void baixarFoto() {
        if (lugar == null || lugar.foto == null || lugar.foto.isEmpty()) return;
        final String url = lugar.foto;
        if (Varredura.foto(url) != null) return;
        new Thread(() -> {
            Bitmap b = Avisos.baixarFoto(url);
            if (b != null) {
                Varredura.guardarFoto(url, b);
                h.post(this::desenhar);
            }
        }, "foto-lugar").start();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView texto(String s, float tamanho, int cor) {
        TextView t = new TextView(this);
        t.setText(s == null ? "" : s);
        t.setTextSize(tamanho);
        t.setTextColor(cor);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    /** Campo do topo: mostra (e permite trocar) o lugar pesquisado. */
    private View campoBusca() {
        LinearLayout topo = new LinearLayout(this);
        topo.setOrientation(LinearLayout.HORIZONTAL);
        topo.setPadding(0, (int) dp(8), 0, (int) dp(8));

        EditText campo = new EditText(this);
        campo.setSingleLine(true);
        campo.setText(lugar == null ? "" : lugar.titulo);
        campo.setHint("Rua, bairro, cidade ou país");
        campo.setTextColor(getColor(R.color.textoClaro));
        campo.setTextSize(16f);
        campo.setBackgroundColor(getColor(R.color.fundoCartao));
        campo.setPadding((int) dp(12), (int) dp(10), (int) dp(12), (int) dp(10));
        campo.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        campo.setOnEditorActionListener((v, acao, evento) -> {
            if (acao == EditorInfo.IME_ACTION_SEARCH || acao == EditorInfo.IME_ACTION_DONE
                    || (evento != null && evento.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                pesquisarNome(campo.getText().toString());
                return true;
            }
            return false;
        });
        campo.setOnFocusChangeListener((v, foco) -> {
            if (!foco) {
                campo.setText(lugar == null ? "" : lugar.titulo);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        topo.addView(campo, lp);

        Button ir = new Button(this);
        ir.setText("Ir");
        ir.setOnClickListener(v -> pesquisarNome(campo.getText().toString()));
        topo.addView(ir);

        TextView selo = new TextView(this);
        selo.setText(Prefs.versao(this));
        selo.setTextSize(12f);
        selo.setTextColor(getColor(R.color.dourado));
        selo.setPadding((int) dp(8), 0, 0, 0);
        topo.addView(selo);
        return topo;
    }

    /**
     * Toque no mapa: vale para qualquer lugar, inclusive cidade distante.
     * Procura o ponto de interesse mais próximo dali e abre os fatos dele; se
     * não houver, cria o lugar naquela coordenada e busca a história.
     */
    private void pesquisarLocal(final double lat, final double lon) {
        final Banco bd = Banco.de(this);
        // 1) Já está guardado no celular? Abre na hora (funciona sem internet).
        Banco.Lugar guardado = null;
        for (Banco.Lugar l : bd.proximos(lat, lon, 400, 10)) {
            if (Coletor.temSubstancia(l) && !l.chave.startsWith("mapa:")) {
                guardado = l;
                break;
            }
        }
        if (guardado != null) {
            final Banco.Lugar g = guardado;
            h.post(() -> {
                Toast.makeText(this, "Encontrado aqui: " + g.titulo, Toast.LENGTH_SHORT).show();
                carregar(g.chave);
            });
            return;
        }
        Toast.makeText(this, "🔎 Pesquisando este ponto…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Banco.Lugar escolhido = null;
            String chave = null;

            List<Banco.Lugar> perto = bd.proximos(lat, lon, 600, 10);
            for (Banco.Lugar l : perto) {
                if (!Coletor.temSubstancia(l)) continue;
                escolhido = l;
                break;
            }

            if (escolhido == null) {
                // Não está no banco: procura na Wikipédia e no mapa daquele ponto
                List<Fontes.Disp> wiki = Fontes.buscarWikipedia(lat, lon, 800);
                Fontes.Disp melhor = null;
                for (Fontes.Disp d : wiki) {
                    if (melhor == null || d.forca > melhor.forca) melhor = d;
                }
                if (melhor != null) {
                    Banco.Lugar l = new Banco.Lugar();
                    l.chave = melhor.chave;
                    l.kind = melhor.kind;
                    l.titulo = melhor.name;
                    l.lat = melhor.lat;
                    l.lon = melhor.lon;
                    l.metros = melhor.distancia;
                    l.forca = melhor.forca;
                    bd.salvarBase(l);
                    escolhido = bd.porChave(melhor.chave);
                }
            }

            if (escolhido == null) {
                // Cidade, bairro ou qualquer endereço naquele ponto
                Map<String, Fontes.Disp> ex = Fontes.buscarLugarConteiner(lat, lon);
                Fontes.Disp d = ex.get("bairro") != null ? ex.get("bairro") : ex.get("cidade");
                String titulo = d != null ? d.name
                        : String.format(java.util.Locale.US, "%.4f, %.4f", lat, lon);
                Banco.Lugar l = new Banco.Lugar();
                l.chave = "mapa:" + Math.round(lat * 10000) + ":" + Math.round(lon * 10000);
                l.kind = d != null ? d.kind : "atracao";
                l.titulo = titulo;
                l.lat = lat;
                l.lon = lon;
                l.forca = 5.0;
                bd.salvarBase(l);
                escolhido = bd.porChave(l.chave);
            }

            final Banco.Lugar fim = escolhido;
            h.post(() -> {
                if (fim == null) {
                    Toast.makeText(this, "Não encontrei informação neste ponto.", Toast.LENGTH_SHORT).show();
                } else {
                    fixo = true;
                    carregar(fim.chave);
                }
            });
        }, "pesquisa-ponto").start();
    }

    /** Pesquisa pelo nome digitado no topo e troca a tela para o resultado. */
    private void pesquisarNome(String nome) {
        final String termo = nome == null ? "" : nome.trim();
        if (termo.isEmpty()) return;
        View vAtual = getCurrentFocus();
        if (vAtual != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(vAtual.getWindowToken(), 0);
        }
        Toast.makeText(this, "Pesquisando " + termo + "…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Banco bd = Banco.de(this);
            Banco.Lugar achado = null;

            // 1) já está guardado?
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

            // 2) procura pela Wikipédia (com ou sem prefixo de tipo)
            if (achado == null) {
                Fontes.Disp d = Fontes.wikipediaPorTitulo(termo, 0, 0, "atracao");
                String titulo = d != null ? d.name : termo;
                Fontes.Artigo art = Fontes.artigo(titulo);
                if (art.resumo == null || art.resumo.isEmpty()) art = Fontes.artigo(termo);
                if (art.resumo != null && !art.resumo.isEmpty()) {
                    achado = montarLugarManual(bd, art.titulo, 0, 0, "wiki");
                    String qid = Fontes.qidPorTitulo(art.titulo);
                    if (qid != null) bd.atualizarCampo(achado.chave, "wikidata", qid);
                }
            }

            // 3) procura no mapa (OpenStreetMap) — rua, bairro, cidade ou país
            if (achado == null) {
                double[] pos = nominatim(termo);
                if (pos != null) {
                    achado = montarLugarManual(bd, termo, pos[0], pos[1], "atracao");
                    Fontes.Wikic wi = qidDoLugar(achado);
                    if (wi != null) {
                        bd.atualizarCampo(achado.chave, "wikidata", wi.qid);
                    }
                }
            }

            final Banco.Lugar fim = achado;
            h.post(() -> {
                if (fim == null) {
                    Toast.makeText(this, "Não encontrei \"" + termo + "\".", Toast.LENGTH_LONG).show();
                    desenhar();
                } else {
                    carregar(fim.chave);
                }
            });
        }, "pesquisa-nome").start();
    }

    private Fontes.Wikic qidDoLugar(Banco.Lugar l) {
        String qid = Fontes.qidPorTitulo(l.titulo);
        if (qid == null) return null;
        java.util.Set<String> ids = new java.util.HashSet<>();
        ids.add(qid);
        return Fontes.wikidataPorIds(ids).get(qid);
    }

    static Banco.Lugar montarLugarManual(Banco bd, String titulo, double lat, double lon, String kind) {
        Banco.Lugar l = new Banco.Lugar();
        l.chave = "manual:" + titulo.toLowerCase(java.util.Locale.ROOT) + ":" + Math.round(lat * 1000) + ":" + Math.round(lon * 1000);
        l.kind = kind;
        l.titulo = titulo;
        l.lat = lat;
        l.lon = lon;
        l.forca = 5.0;
        bd.salvarBase(l);
        Banco.Lugar s = bd.porChave(l.chave);
        return s == null ? l : s;
    }

    private double[] nominatim(String termo) {
        try {
            String url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&q="
                    + Fontes.urlEncode(termo);
            String raw = Fontes.httpTexto(url);
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            if (arr.length() > 0) {
                org.json.JSONObject o = arr.getJSONObject(0);
                return new double[]{o.getDouble("lat"), o.getDouble("lon")};
            }
        } catch (Exception e) {
            Log.d("nominatim: " + e);
        }
        return null;
    }

    /** Aba de atalhos no topo do conteúdo. */
    private View abaAtalhos() {
        LinearLayout barra = new LinearLayout(this);
        barra.setOrientation(LinearLayout.HORIZONTAL);
        barra.setPadding(0, (int) dp(4), 0, (int) dp(10));

        // Botão para reacoplar ao GPS (só quando o ponto foi escolhido pelo usuário)
        Button refazer = new Button(this);
        refazer.setText(fixo ? "🎯 Voltar ao GPS" : "📡 Acompanhando GPS");
        refazer.setTextSize(13f);
        refazer.setTextColor(fixo ? getColor(R.color.textoClaro) : getColor(R.color.verdeOk));
        refazer.setOnClickListener(v -> voltarAoGps());
        barra.addView(refazer);

        Button locais = new Button(this);
        locais.setText("📍 Por perto");
        locais.setTextSize(13f);
        locais.setOnClickListener(v -> mostrarProximos());
        barra.addView(locais);

        Button fontes = new Button(this);
        fontes.setText("🔎 Fontes");
        fontes.setTextSize(13f);
        fontes.setOnClickListener(v -> mostrarFontes());
        barra.addView(fontes);

        Button hermes = new Button(this);
        hermes.setText(completoPedido ? "⏳ Aprofundando…" : "🧭 Aprofundar");
        hermes.setTextSize(13f);
        hermes.setOnClickListener(v -> pedirProfundidade());
        barra.addView(hermes);
        return barra;
    }

    /**
     * Mostra um ponto escolhido no mapa imediatamente: preenche o que eu já sei
     * (nome do bairro/cidade daqui do celular, sem internet), abre a tela e deixa
     * o resto (fatos, foto) carregando em segundo plano.
     */
    private void mostrarPontoRapido(final double lat, final double lon) {
        final Banco bd = Banco.de(this);
        final Prefs p = Prefs.de(this);
        fixo = true;

        // Nome provisório: coordenada + bairro/cidade que já está guardado
        Banco.Lugar rascunho = new Banco.Lugar();
        rascunho.chave = "mapa:" + Math.round(lat * 10000) + ":" + Math.round(lon * 10000);
        rascunho.kind = "atracao";
        rascunho.titulo = nomeProvisorio(lat, lon);
        rascunho.lat = lat;
        rascunho.lon = lon;
        rascunho.forca = 5.0;
        bd.salvarBase(rascunho);
        Banco.Lugar salvo = bd.porChave(rascunho.chave);
        if (salvo != null) {
            lugar = salvo;
            bd.registrarHistorico(salvo.chave);
            p.setLugarAberto(salvo.chave);
            desenhar();
            // Sinaliza no topo que está pesquisando
            Toast.makeText(this, "🔎 Pesquisando este ponto…", Toast.LENGTH_SHORT).show();
        }

        new Thread(() -> {
            // 1º: o lugar que contém o ponto (bairro, cidade) — rápido e já conhecido
            try {
                java.util.Map<String, Fontes.Disp> ex = Fontes.buscarLugarConteiner(lat, lon);
                Fontes.Disp bairro = ex.get("bairro");
                Fontes.Disp cidade = ex.get("cidade");
                Fontes.Disp alvo = bairro != null ? bairro : cidade;
                if (alvo != null) {
                    bd.atualizarCampo(rascunho.chave, "titulo", alvo.kind.equals("bairro")
                            ? alvo.name : alvo.name);
                    bd.atualizarCampo(rascunho.chave, "kind", alvo.kind);
                }
                h.post(this::desenhar);
            } catch (Exception e) {
                Log.d("ponto rapido bairro: " + e);
            }
            // 2º: o ponto de interesse mais próximo dali
            pesquisarLocal(lat, lon);
        }, "ponto-rapido").start();
    }

    /** Nome antes de qualquer pesquisa: bairro/cidade já guardado no celular. */
    private String nomeProvisorio(double lat, double lon) {
        Banco bd = Banco.de(this);
        String bairro = null, cidade = null;
        for (Banco.Lugar l : bd.proximos(lat, lon, 50000, 200)) {
            if ("cidade".equals(l.kind) && cidade == null) cidade = l.titulo;
            if ("bairro".equals(l.kind) && bairro == null) bairro = Fontes.limparNome(l.titulo);
        }
        if (bairro != null) return bairro;
        if (cidade != null) return cidade;
        return String.format(java.util.Locale.US, "%.4f, %.4f", lat, lon);
    }

    /** Volta a acompanhar o GPS: abre o lugar que está por perto agora. */
    private void voltarAoGps() {
        Prefs p = Prefs.de(this);
        String chave = p.chaveLugarAberto();
        Banco.Lugar perto = null;
        if (chave != null) perto = Banco.de(this).porChave(chave);
        if (perto == null) {
            // procura pelo GPS
            android.location.LocationManager lm =
                    (android.location.LocationManager) getSystemService(android.content.Context.LOCATION_SERVICE);
            android.location.Location loc = null;
            try {
                if (androidx.core.content.ContextCompat.checkSelfPermission(this,
                        android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                    if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                }
            } catch (Exception ignored) {
            }
            if (loc != null) {
                for (Banco.Lugar l : Banco.de(this).proximos(loc.getLatitude(), loc.getLongitude(), p.raio(), 20)) {
                    if (Coletor.temSubstancia(l)) {
                        perto = l;
                        break;
                    }
                }
            }
        }
        if (perto == null) {
            Toast.makeText(this, "Ainda sem posição do GPS.", Toast.LENGTH_SHORT).show();
            return;
        }
        carregarAutomatico(perto.chave);
    }

    /** Faixa curta explicando o modo (sem trocar de tela). */
    private void mostrarFaixa(String texto) {
        Toast.makeText(this, texto, Toast.LENGTH_SHORT).show();
    }

    /** Lista curta dos lugares mais próximos, para pular de ponto em ponto. */
    private void mostrarProximos() {
        Banco bd = Banco.de(this);
        double lat = lugar.lat, lon = lugar.lon;
        java.util.List<Banco.Lugar> perto = bd.proximos(lat, lon, prefs().tolerancia(), 25);
        if (perto.isEmpty()) {
            Toast.makeText(this, "Nenhum outro lugar guardado por aqui ainda.", Toast.LENGTH_SHORT).show();
            return;
        }
        java.util.List<String> nomes = new java.util.ArrayList<>();
        java.util.List<Banco.Lugar> validos = new java.util.ArrayList<>();
        for (Banco.Lugar l : perto) {
            if (l.chave.equals(lugar.chave)) continue;
            nomes.add(l.titulo + "  ·  " + ServicoGuia.distTexto(l.distancia(lat, lon)));
            validos.add(l);
            if (nomes.size() >= 25) break;
        }
        new AlertDialog.Builder(this)
                .setTitle("Por perto (" + ServicoGuia.distTexto(1).replace("a ", "") + ")")
                .setItems(nomes.toArray(new String[0]), (d, w) -> {
                    fixo = true;
                    carregar(validos.get(w).chave);
                })
                .show();
    }

    private void mostrarFontes() {
        String txt = lugar.fontes == null || lugar.fontes.isEmpty()
                ? "As fontes aparecem quando a história é completada."
                : String.join("\n", Coletor.linhasFontes(lugar.fontes));
        new AlertDialog.Builder(this)
                .setTitle("Fontes")
                .setMessage(txt)
                .setPositiveButton("OK", null)
                .show();
    }

    private Prefs prefs() {
        return Prefs.de(this);
    }

    /**
     * Pede uma pesquisa histórica mais profunda: manda a rua, o bairro e as
     * coordenadas para a IA (ou abre o Hermes no Telegram, ou copia o pedido).
     * O pedido é o de um professor de história e geografia: nomes, datas e
     * fatos específicos daquele endereço.
     */
    private void pedirProfundidade() {
        Prefs p = Prefs.de(this);
        if (p.modo() == Prefs.MODO_CONVENCIONAL) {
            escolherDestinoProfundidade();
            return;
        }
        if (!p.temChaveIA()) {
            escolherDestinoProfundidade();
            return;
        }
        Toast.makeText(this, "Pesquisando a história do endereço…", Toast.LENGTH_SHORT).show();
        final Banco.Lugar l = lugar;
        final int modo = p.modo() == Prefs.MODO_PROFUNDA ? Prefs.MODO_PROFUNDA : Prefs.MODO_INTELIGENTE;
        new Thread(() -> {
            String aula = Assistente.gerar(p, l, null, null, modo);
            if (aula == null) aula = Assistente.gerar(p, l, null, null, Prefs.MODO_PROFUNDA);
            final String fim = aula;
            h.post(() -> {
                if (fim == null) {
                    Toast.makeText(this, "A IA não respondeu. Vou abrir o Hermes no Telegram.", Toast.LENGTH_LONG).show();
                    escolherDestinoProfundidade();
                    return;
                }
                Banco.de(this).marcarAula(l.chave, fim, Prefs.MODO_PROFUNDA);
                carregar(l.chave);
            });
        }, "profunda").start();
    }

    private void escolherDestinoProfundidade() {
        String[] opcoes = {"Enviar para o Hermes no Telegram", "Enviar para o Telegram (já aberto)", "Copiar o pedido"};
        new AlertDialog.Builder(this)
                .setTitle("Pesquisa aprofundada")
                .setItems(opcoes, (d, w) -> {
                    String pedido = Assistente.pedidoHistorico(this, lugar);
                    if (w == 0) {
                        abrirTelegramHermes(pedido);
                    } else if (w == 1) {
                        copiar(pedido);
                        abrirTelegram("");
                    } else {
                        copiar(pedido);
                    }
                })
                .show();
    }

    private void copiar(String texto) {
        android.content.ClipboardManager cb =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cb != null) cb.setPrimaryClip(android.content.ClipData.newPlainText("pedido", texto));
        Toast.makeText(this, "Pedido copiado.", Toast.LENGTH_SHORT).show();
    }

    private void abrirTelegram(String bot) {
        String alvo = (bot == null || bot.isEmpty()) ? "https://t.me" : "https://t.me/" + bot;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(alvo)));
        } catch (Exception e) {
            Toast.makeText(this, "Telegram não encontrado.", Toast.LENGTH_SHORT).show();
        }
    }

    /** Abre o Telegram no Hermes com o pedido pronto (se o bot aceitar link com texto). */
    private void abrirTelegramHermes(String pedido) {
        String url = "https://t.me/rimonier_bot?text=" + Uri.encode(pedido);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            copiar(pedido);
            abrirTelegram("");
        }
    }

    /** Um card de fato: frase em destaque, ano e fonte embaixo. */
    private View cardFato(Fontes.Fato f, boolean destaque) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) dp(12);
        card.setPadding(pad, pad, pad, pad);
        card.setBackgroundColor(destaque ? getColor(R.color.fundoCartao) : getColor(R.color.fundoEscuro2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, (int) dp(8));
        card.setLayoutParams(lp);

        // Card maior: o fato aparece inteiro (parágrafo completo), sem cortar.
        TextView frase = texto(f.frase, 15f, getColor(R.color.textoClaro));
        frase.setLineSpacing(dp(5), 1.05f);
        frase.setPadding(0, (int) dp(2), 0, (int) dp(2));
        card.addView(frase);

        LinearLayout rodape = new LinearLayout(this);
        rodape.setOrientation(LinearLayout.HORIZONTAL);
        rodape.setPadding(0, (int) dp(8), 0, 0);
        if (f.ano > 0) {
            TextView ano = texto(String.valueOf(f.ano), 12f, getColor(R.color.dourado));
            ano.setTypeface(null, Typeface.BOLD);
            rodape.addView(ano);
        }
        TextView fonte = texto(f.fonte == null || f.fonte.isEmpty() ? "" : "  ·  " + f.fonte,
                11f, getColor(R.color.textoSuave));
        rodape.addView(fonte);
        if (destaque) {
            TextView novo = texto("  ·  NOVO", 11f, getColor(R.color.dourado));
            novo.setTypeface(null, Typeface.BOLD);
            rodape.addView(novo);
        }
        card.addView(rodape);
        return card;
    }

    /** Fatos do banco em ordem sorteada — o primeiro é sempre fatos diferentes. */
    private List<Fontes.Fato> fatosSorteados(Banco.Lugar l) {
        List<Fontes.Fato> lista = new ArrayList<>();
        if (l.fatos == null || l.fatos.isEmpty()) return lista;
        for (String linha : l.fatos.split("\n")) {
            Fontes.Fato f = Fontes.Fato.deLinha(linha);
            if (f != null && f.frase != null && !f.frase.trim().isEmpty()) lista.add(f);
        }
        java.util.Collections.shuffle(lista, new java.util.Random(System.nanoTime()));
        return lista;
    }

    /** Tela: campo no topo + conteúdo. */
    private void desenhar() {
        if (lugar == null) return;
        if (mapa != null) {
            mapa.onDetach();
            mapa = null;
        }

        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(getColor(R.color.fundoEscuro));
        raiz.addView(campoBusca());

        ScrollView sv = new ScrollView(this);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding((int) dp(18), (int) dp(4), (int) dp(18), (int) dp(30));
        sv.addView(ll);
        raiz.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView tipo = texto((lugar.tipo == null ? "Ponto de interesse" : lugar.tipo)
                + (lugar.metros > 0 ? " · " + ServicoGuia.distTexto(lugar.metros) : ""),
                13f, getColor(R.color.dourado));
        tipo.setTypeface(null, Typeface.BOLD);
        tipo.setAllCaps(true);
        tipo.setLetterSpacing(0.08f);
        ll.addView(tipo);

        TextView titulo = texto(lugar.titulo, 30f, getColor(R.color.textoClaro));
        titulo.setTypeface(null, Typeface.BOLD);
        titulo.setPadding(0, (int) dp(6), 0, (int) dp(8));
        ll.addView(titulo);

        // Aba de atalhos, no topo, no lugar do texto corrido
        ll.addView(abaAtalhos());

        // Foto
        Bitmap foto = Varredura.foto(lugar.foto);
        if (foto != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(foto);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ll.addView(iv, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) dp(160)));
        } else if (lugar.foto != null && !lugar.foto.isEmpty()) {
            ll.addView(new ProgressBar(this));
        }

        // Mapa (só quando há posição)
        if ((lugar.lat != 0 || lugar.lon != 0) && !"facilidade".equals(lugar.kind)) {
            mapa = new MapView(this);
            mapa.setTileSource(TileSourceFactory.MAPNIK);
            mapa.setMultiTouchControls(false);
            mapa.getController().setZoom(16.0);
            mapa.getController().setCenter(new GeoPoint(lugar.lat, lugar.lon));
            Marker m = new Marker(mapa);
            m.setPosition(new GeoPoint(lugar.lat, lugar.lon));
            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            mapa.getOverlays().add(m);
            // Mapa ocupa a largura toda da tela (encostado nas bordas)
            ll.setPadding((int) dp(18), (int) dp(4), (int) dp(18), (int) dp(30));
            LinearLayout.LayoutParams lpMapa = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) dp(260));
            lpMapa.setMargins(-(int) dp(18), (int) dp(6), -(int) dp(18), (int) dp(6));
            ll.addView(mapa, lpMapa);
            // Tocar em qualquer ponto do mapa pesquisa esse lugar: abre os fatos do
            // ponto de interesse mais próximo dali, ou cria o lugar na hora.
            mapa.getOverlays().add(new org.osmdroid.views.overlay.MapEventsOverlay(
                    new org.osmdroid.events.MapEventsReceiver() {
                        @Override
                        public boolean singleTapConfirmedHelper(org.osmdroid.util.GeoPoint p) {
                            pesquisarLocal(p.getLatitude(), p.getLongitude());
                            return true;
                        }

                        @Override
                        public boolean longPressHelper(org.osmdroid.util.GeoPoint p) {
                            pesquisarLocal(p.getLatitude(), p.getLongitude());
                            return true;
                        }
                    }));
        }

        if (lugar.endereco != null && lugar.endereco.startsWith("dicionarioderuas:")) {
            TextView ant = texto("📜 Dicionário de Ruas de São Paulo — história oficial da rua",
                    12f, getColor(R.color.dourado));
            ant.setPadding(0, 0, 0, (int) dp(4));
            ll.addView(ant);
        } else if (lugar.endereco != null && !lugar.endereco.isEmpty()) {
            TextView end = texto(lugar.endereco, 12f, getColor(R.color.textoSuave));
            end.setPadding(0, 0, 0, (int) dp(4));
            ll.addView(end);
        }

        // FATOS em cards, em ordem sorteada: cada visita começa por um card
        // diferente (nunca os mesmos fatos sempre no topo).
        List<Fontes.Fato> fatos = fatosSorteados(lugar);
        if (!fatos.isEmpty()) {
            TextView rot = texto("Fatos · " + fatos.size(), 12f, getColor(R.color.dourado));
            rot.setTypeface(null, Typeface.BOLD);
            rot.setAllCaps(true);
            rot.setPadding(0, (int) dp(18), 0, (int) dp(6));
            ll.addView(rot);
            int max = Math.min(10, fatos.size());
            for (int i = 0; i < max; i++) {
                ll.addView(cardFato(fatos.get(i), i == 0));
            }
            if (fatos.size() > max) {
                TextView mais = texto("Mais " + (fatos.size() - max) + " fatos guardados", 13f,
                        getColor(R.color.textoSuave));
                mais.setPadding(0, (int) dp(4), 0, 0);
                ll.addView(mais);
            }
        }

        // História oficial da rua (Dicionário de Ruas): entra antes do resumo
        if (lugar.historicoRuaSP != null && !lugar.historicoRuaSP.isEmpty()) {
            TextView rotR = texto("História da rua", 12f, getColor(R.color.dourado));
            rotR.setTypeface(null, Typeface.BOLD);
            rotR.setAllCaps(true);
            rotR.setPadding(0, (int) dp(18), 0, (int) dp(6));
            ll.addView(rotR);
            final boolean[] abertoRua = {false};
            TextView corpoRua = texto(Coletor.recortar(lugar.historicoRuaSP, 700), 15f,
                    getColor(R.color.textoClaro));
            corpoRua.setOnClickListener(v -> {
                abertoRua[0] = !abertoRua[0];
                corpoRua.setText(abertoRua[0] ? lugar.historicoRuaSP
                        : Coletor.recortar(lugar.historicoRuaSP, 700));
            });
            ll.addView(corpoRua);
            if (lugar.fotoAntiga != null && !lugar.fotoAntiga.isEmpty()) {
                TextView leg = texto("Foto antiga · Dicionário de Ruas (Prefeitura de SP)",
                        11f, getColor(R.color.textoSuave));
                leg.setPadding(0, (int) dp(10), 0, (int) dp(4));
                ll.addView(leg);
                ImageView iv = new ImageView(this);
                iv.setAdjustViewBounds(true);
                LinearLayout.LayoutParams lpF = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, (int) dp(200));
                lpF.setMargins(-(int) dp(18), 0, -(int) dp(18), 0);
                ll.addView(iv, lpF);
                final String urlF = lugar.fotoAntiga;
                Bitmap bF = Varredura.foto(urlF);
                if (bF != null) {
                    iv.setImageBitmap(bF);
                } else {
                    iv.setBackgroundColor(getColor(R.color.fundoCartao));
                    new Thread(() -> {
                        Bitmap bb = Avisos.baixarFoto(urlF);
                        if (bb != null) {
                            Varredura.guardarFoto(urlF, bb);
                            h.post(() -> iv.setImageBitmap(bb));
                        }
                    }, "foto-antiga").start();
                }
            }
        }

        // Aula (IA) ou resumo da Wikipédia
        String principal = null;
        String rotulo = null;
        if (lugar.aula != null && !lugar.aula.trim().isEmpty()) {
            principal = lugar.aula;
            rotulo = "Aula · " + Prefs.nomeModo(lugar.modoAula);
        } else if (lugar.resumo != null && !lugar.resumo.isEmpty()) {
            principal = lugar.resumo;
            rotulo = "Wikipédia";
        }
        if (principal != null) {
            TextView rot = texto(rotulo, 12f, getColor(R.color.textoSuave));
            rot.setPadding(0, (int) dp(18), 0, (int) dp(6));
            ll.addView(rot);
            ll.addView(texto(principal, 17f, getColor(R.color.textoClaro)));
        } else if (carregando) {
            LinearLayout prep = new LinearLayout(this);
            prep.setOrientation(LinearLayout.HORIZONTAL);
            prep.setGravity(Gravity.CENTER_VERTICAL);
            prep.setPadding(0, (int) dp(20), 0, 0);
            prep.addView(new ProgressBar(this));
            TextView aguardando = texto("Preparando a história…", 15f, getColor(R.color.textoSuave));
            aguardando.setPadding((int) dp(10), 0, 0, 0);
            prep.addView(aguardando);
            ll.addView(prep);
        }

        if (lugar.curiosidade != null && !lugar.curiosidade.isEmpty()) {
            TextView rot = texto("No mapa", 12f, getColor(R.color.textoSuave));
            rot.setPadding(0, (int) dp(18), 0, (int) dp(6));
            ll.addView(rot);
            ll.addView(texto(lugar.curiosidade, 15f, getColor(R.color.textoSuave)));
        }

        if (lugar.historia != null && !lugar.historia.isEmpty()) {
            final boolean[] aberto = {completoPedido};
            TextView botaoHist = new TextView(this);
            botaoHist.setText(aberto[0] ? "Recolher a história" : "Ver a história completa");
            botaoHist.setTextColor(getColor(R.color.dourado));
            botaoHist.setTextSize(15f);
            botaoHist.setPadding(0, (int) dp(18), 0, (int) dp(6));
            TextView historico = texto(Coletor.recortar(lugar.historia, mostrarTudo ? 100000 : 2200),
                    15f, getColor(R.color.textoClaro));
            historico.setVisibility(aberto[0] ? View.VISIBLE : View.GONE);
            botaoHist.setOnClickListener(v -> {
                aberto[0] = !aberto[0];
                historico.setVisibility(aberto[0] ? View.VISIBLE : View.GONE);
                botaoHist.setText(aberto[0] ? "Recolher a história" : "Ver a história completa");
            });
            ll.addView(botaoHist);
            ll.addView(historico);
        }

        if (lugar.ibge != null && !lugar.ibge.isEmpty()) {
            TextView rot = texto("IBGE", 12f, getColor(R.color.textoSuave));
            rot.setPadding(0, (int) dp(16), 0, (int) dp(4));
            ll.addView(rot);
            ll.addView(texto(lugar.ibge, 14f, getColor(R.color.textoSuave)));
        }

        // Fotos do Commons
        List<String> fotos = new ArrayList<>();
        if (lugar.fotos != null && !lugar.fotos.isEmpty()) {
            for (String f : lugar.fotos.split("\\|")) if (!f.trim().isEmpty()) fotos.add(f.trim());
        }
        if (!fotos.isEmpty()) {
            TextView rot = texto("Fotos · Wikimedia Commons", 12f, getColor(R.color.textoSuave));
            rot.setPadding(0, (int) dp(18), 0, (int) dp(6));
            ll.addView(rot);
            LinearLayout linha = new LinearLayout(this);
            linha.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < Math.min(3, fotos.size()); i++) {
                final String url = fotos.get(i);
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                Bitmap b = Varredura.foto(url);
                if (b != null) {
                    iv.setImageBitmap(b);
                } else {
                    iv.setBackgroundColor(getColor(R.color.fundoCartao));
                    new Thread(() -> {
                        Bitmap bb = Avisos.baixarFoto(url);
                        if (bb != null) {
                            Varredura.guardarFoto(url, bb);
                            h.post(() -> iv.setImageBitmap(bb));
                        }
                    }, "foto-com").start();
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) dp(90), 1f);
                lp.setMargins((int) dp(2), 0, (int) dp(2), 0);
                linha.addView(iv, lp);
                iv.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (Exception ignored) {
                    }
                });
            }
            ll.addView(linha);
        }

        // Livros e documentos que falam deste lugar
        if (lugar.livros != null && !lugar.livros.isEmpty()) {
            TextView rotL = texto("Livros e documentos", 12f, getColor(R.color.dourado));
            rotL.setTypeface(null, Typeface.BOLD);
            rotL.setAllCaps(true);
            rotL.setPadding(0, (int) dp(18), 0, (int) dp(6));
            ll.addView(rotL);
            for (String linhaLivro : lugar.livros.split("\n")) {
                if (linhaLivro.trim().isEmpty()) continue;
                final String txt = linhaLivro.trim();
                int idx = txt.indexOf("http");
                String rotuloLivro = idx > 0 ? txt.substring(0, idx).replace("—", "·").trim() : txt;
                String site = txt.startsWith("Internet Archive") ? "Archive.org" : "Open Library";
                TextView item = texto("📚 " + site + ": " + rotuloLivro, 13f, getColor(R.color.textoSuave));
                item.setPadding(0, (int) dp(5), 0, 0);
                if (idx > 0) {
                    final String link = txt.substring(idx).trim();
                    item.setTextColor(getColor(R.color.dourado));
                    item.setOnClickListener(v -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
                        } catch (Exception ignored) {
                        }
                    });
                }
                ll.addView(item);
            }
        }

        // Fontes
        if (lugar.fontes != null && !lugar.fontes.isEmpty()) {
            TextView rot = texto("Fontes", 12f, getColor(R.color.textoSuave));
            rot.setPadding(0, (int) dp(16), 0, (int) dp(4));
            ll.addView(rot);
            for (String f : Coletor.linhasFontes(lugar.fontes)) {
                final String textoF = f;
                TextView t = texto(f, 14f, getColor(R.color.dourado));
                t.setPadding(0, (int) dp(4), 0, 0);
                t.setOnClickListener(v -> {
                    int idx = textoF.indexOf("http");
                    if (idx > 0) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(textoF.substring(idx))));
                        } catch (Exception ignored) {
                        }
                    }
                });
                ll.addView(t);
            }
        }

        // Ações
        LinearLayout acoes = new LinearLayout(this);
        acoes.setOrientation(LinearLayout.HORIZONTAL);
        acoes.setPadding(0, (int) dp(24), 0, 0);

        Button favorito = new Button(this);
        favorito.setText(lugar.favorito ? "★ Salvo" : "☆ Salvar");
        favorito.setOnClickListener(v -> {
            Banco bd = Banco.de(this);
            Banco.Lugar atual = bd.porChave(lugar.chave);
            boolean novo = atual == null || !atual.favorito;
            bd.setFavorito(lugar.chave, novo);
            lugar.favorito = novo;
            desenhar();
        });
        acoes.addView(favorito);

        Button gerar = new Button(this);
        Prefs prefs = Prefs.de(this);
        gerar.setText(prefs.temChaveIA() ? "Aula com IA" : "IA (sem chave)");
        gerar.setOnClickListener(v -> {
            Prefs p = Prefs.de(this);
            if (!p.temChaveIA()) {
                new AlertDialog.Builder(this)
                        .setTitle("IA opcional")
                        .setMessage("O app funciona com a Wikipédia. Para a aula por IA, cadastre a chave em Ajustes → Assistente de IA.")
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }
            if (p.modo() == Prefs.MODO_CONVENCIONAL) {
                p.setModo(Prefs.MODO_INTELIGENTE);
            }
            bancoLimparAula();
            Toast.makeText(this, "Preparando a aula…", Toast.LENGTH_SHORT).show();
            completar();
        });
        acoes.addView(gerar);

        Button fechar = new Button(this);
        fechar.setText("Fechar");
        fechar.setOnClickListener(v -> finish());
        acoes.addView(fechar);
        ll.addView(acoes);

        // Arrastar para baixo = atualizar este ponto (rebaixa a história)
        androidx.swiperefreshlayout.widget.SwipeRefreshLayout sw =
                new androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this);
        sw.addView(raiz);
        sw.setOnRefreshListener(() -> {
            Toast.makeText(this, "Atualizando este ponto…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    if (lugar != null) {
                        Banco.de(this).limparCampos(lugar.chave,
                                "fatos", "livros", "historico_ruasp", "curiosidade");
                        Varredura.completar(this, lugar);
                    }
                } catch (Exception e) {
                    Log.d("atualizar ponto: " + e);
                }
                h.post(() -> {
                    sw.setRefreshing(false);
                    if (lugar != null) carregar(lugar.chave);
                });
            }, "atualizar-ponto").start();
        });
        setContentView(sw);
    }

    private void bancoLimparAula() {
        Banco.de(this).limparAula(lugar.chave);
        Banco.Lugar l = Banco.de(this).porChave(lugar.chave);
        if (l != null) lugar = l;
    }
}
