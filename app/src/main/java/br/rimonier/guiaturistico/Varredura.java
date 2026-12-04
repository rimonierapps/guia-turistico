package br.rimonier.guiaturistico;

import android.content.Context;
import android.graphics.Bitmap;
import android.location.Location;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A "varredura": descobre os pontos no raio, baixa a história de cada um e
 * deixa tudo guardado. É o que permite a tela abrir já com o conteúdo.
 *
 * Custo baixo: só baixa o que ainda não tem, no máximo alguns lugares por vez,
 * e nunca refaz na mesma hora.
 */
final class Varredura {

    private Varredura() {}

    /** Última posição varrida (para decidir se vale andar de novo). */
    static volatile double ultimaLat = 0, ultimaLon = 0;

    /** Cache em memória das fotos (para abrir a tela na hora). */
    private static final Map<String, Bitmap> FOTOS = new LinkedHashMap<String, Bitmap>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
            return size() > 12;
        }
    };

    static Bitmap foto(String url) {
        return url == null ? null : FOTOS.get(url);
    }

    static void guardarFoto(String url, Bitmap b) {
        if (url != null && b != null) FOTOS.put(url, b);
    }

    /**
     * A varredura decide o que mostrar conforme o lugar da rodada:
     * - primeira vez no bairro: panorama geral (é o que se espera de quem chega);
     * - voltando ao bairro: foco nas ruas e pontos principais;
     * - a cada passo por perto: pontos novos do raio.
     * Se a pessoa continua na mesma região, não gasta bateria à toa.
     */
    static void rodar(Context ctx, Location loc) {
        try {
            long inicio = System.currentTimeMillis();
            Banco bd = Banco.de(ctx);
            Prefs p = Prefs.de(ctx);
            double lat = loc.getLatitude(), lon = loc.getLongitude();
            int raio = p.raio();

            Map<String, Fontes.Disp> externos = Fontes.buscarLugarConteiner(lat, lon);
            Fontes.Disp bairro = p.fonteLigada("OpenStreetMap") ? externos.get("bairro") : null;
            Fontes.Disp cidade = p.fonteLigada("OpenStreetMap") ? externos.get("cidade") : null;

            // A região é o bairro (ou a cidade). O histórico decide o foco.
            String regiaoChave;
            String regiaoNome;
            if (bairro != null) {
                regiaoChave = bairro.chave;
                regiaoNome = bairro.name;
            } else if (cidade != null) {
                regiaoChave = cidade.chave;
                regiaoNome = cidade.name;
            } else {
                regiaoChave = "regiao:" + Math.round(lat * 10) + ":" + Math.round(lon * 10);
                regiaoNome = "região " + String.format(java.util.Locale.US, "%.2f, %.2f", lat, lon);
            }
            Banco.Regiao regiao = bd.visitarRegiao(regiaoChave, regiaoNome);
            p.setRegiaoAtual(regiaoChave);
            boolean primeiraVez = regiao.primeiraVez;

            // O que trazer, conforme o foco
            List<Fontes.Disp> descobertos = new ArrayList<>();
            if (p.fonteLigada("OpenStreetMap")) {
                descobertos.addAll(Fontes.buscarOverpass(lat, lon, p.facilidades(), raio));
            }
            // Fontes turísticas e de gazetteer (grátis, com cadastro)
            if (p.fonteLigada("OpenTripMap")) {
                descobertos.addAll(Fontes.buscarOpenTripMap(lat, lon, raio, p.chaveOpenTripMap()));
            }
            if (primeiraVez) {
                // Chegou agora: panorama do bairro e da cidade primeiro
                if (p.fonteLigada("Wikipédia") || p.fonteLigada("Wikidata")) {
                    descobertos.addAll(Fontes.buscarWikipedia(lat, lon, raio));
                }
                if (bairro != null) descobertos.add(bairro);
                if (cidade != null) descobertos.add(cidade);
            } else {
                // Já conhece o bairro: foco nas ruas e pontos principais
                List<Fontes.Disp> wiki = Fontes.buscarWikipedia(lat, lon, raio);
                for (Fontes.Disp d : wiki) {
                    if (d.forca >= 1.9 || d.distancia <= raio * 0.6) descobertos.add(d);
                }
                if (cidade != null) descobertos.add(cidade);
            }

            for (Fontes.Disp d : descobertos) {
                Banco.Lugar l = new Banco.Lugar();
                l.chave = d.chave;
                l.kind = d.kind;
                l.titulo = d.name;
                l.lat = d.lat;
                l.lon = d.lon;
                l.metros = d.distancia;
                l.forca = d.forca;
                bd.salvarBase(l);
            }

            // Prioridade: o importante perto primeiro. Mas sem bateria sobrando.
            List<Banco.Lugar> candidatos = new ArrayList<>();
            for (Fontes.Disp d : descobertos) {
                Banco.Lugar salvo = bd.porChave(d.chave);
                if (salvo != null) candidatos.add(salvo);
            }
            candidatos.sort((a, b) -> Double.compare(b.forca - b.metros / 500.0, a.forca - a.metros / 500.0));

            // Raio grande (10 km ou mais): mostra muitos pontos, mas baixa a história
            // só dos mais importantes — o resto fica no mapa para o usuário tocar.
            int limite = primeiraVez ? Fontes.MAX_TEXTO_COMPLETO : Fontes.MAX_TEXTO_COMPLETO;
            if (p.facilidades()) limite = Fontes.MAX_TEXTO_COMPLETO;
            int feitos = 0;
            for (Banco.Lugar l : candidatos) {
                if (feitos >= limite) break;
                if (l.fatos != null && !l.fatos.isEmpty() && l.resumo != null && !l.resumo.isEmpty()) continue;
                try {
                    Coletor.coletar(ctx, l);
                    feitos++;
                } catch (Exception e) {
                    Log.d("coletar: " + e);
                }
            }

            // Bairro e cidade por último: dão o panorama de fundo
            Banco.Lugar bairroL = bairro != null ? bd.porChave(bairro.chave) : null;
            Banco.Lugar cidadeL = cidade != null ? bd.porChave(cidade.chave) : null;
            if (bairroL != null && (bairroL.historia == null || bairroL.historia.isEmpty())) {
                Coletor.coletar(ctx, bairroL);
            }
            if (cidadeL != null && (cidadeL.resumo == null || cidadeL.resumo.isEmpty())) {
                Coletor.coletar(ctx, cidadeL);
            }

            // O que está logo à frente (até a tolerância), só com o resumo curto
            if (primeiraVez) preencherPerto(ctx, bd, lat, lon);

            garantirFatoHistorico(ctx, bd, lat, lon, raio);

            // Nomes do lugar: endereço oficial e nomes antigos
            gravarGazetteer(ctx, bd, lat, lon, p);

            ultimaLat = lat;
            ultimaLon = lon;
            p.setUltimaVarredura(System.currentTimeMillis());
            p.setUltimaVarreduraLocal(System.currentTimeMillis());
            Log.d("varredura " + (primeiraVez ? "(1ª vez em " + regiaoNome + ")" : "(de volta a " + regiaoNome + ")")
                    + " em " + (System.currentTimeMillis() - inicio) + " ms; "
                    + bd.contar() + " lugares, " + bd.contarComHistoria() + " com fato/história");
        } catch (Exception e) {
            Log.d("varredura geral: " + e);
        }
    }

    /**
     * Garante que a tela de um lugar específico tenha conteúdo: se o que veio
     * da varredura não bastar, completa agora (é rápido: 2 ou 3 pedidos).
     */
    static void completar(Context ctx, Banco.Lugar l) {
        if (l == null) return;
        try {
            if (l.foto != null && !l.foto.isEmpty() && foto(l.foto) == null) {
                Bitmap b = Avisos.baixarFoto(l.foto);
                guardarFoto(l.foto, b);
            }
            Coletor.coletar(ctx, l);
        } catch (Exception e) {
            Log.d("completar: " + e);
        }
    }

    /** Endereço oficial e nomes antigos do ponto onde a pessoa está. */
    static void gravarGazetteer(Context ctx, Banco bd, double lat, double lon, Prefs p) {
        try {
            Fontes.Disp cidade = null, bairro = null;
            java.util.Map<String, Fontes.Disp> ex = Fontes.buscarLugarConteiner(lat, lon);
            if (ex.get("cidade") != null) cidade = ex.get("cidade");
            if (ex.get("bairro") != null) bairro = ex.get("bairro");
            Fontes.Disp alvo = bairro != null ? bairro : cidade;
            if (alvo == null) return;
            Banco.Lugar l = bd.porChave(alvo.chave);
            if (l == null) return;
            StringBuilder sb = new StringBuilder();
            if (p.fonteLigada("Nominatim") && (l.endereco == null || l.endereco.isEmpty())) {
                String end = Fontes.buscarEnderecoNominatim(lat, lon);
                if (end != null) {
                    bd.atualizarCampo(l.chave, "endereco", end);
                }
                sb.append(end == null ? "" : end);
            }
            if (p.fonteLigada("GeoNames") && (l.curiosidade == null || l.curiosidade.isEmpty())) {
                java.util.Map<String, String> g = Fontes.buscarGeoNames(lat, lon, p.usuarioGeoNames());
                StringBuilder txt = new StringBuilder();
                for (java.util.Map.Entry<String, String> e : g.entrySet()) {
                    if (txt.length() > 0) txt.append(" · ");
                    txt.append(e.getKey()).append(": ").append(e.getValue());
                }
                if (txt.length() > 0) bd.atualizarCampo(l.chave, "curiosidade", txt.toString());
            }
        } catch (Exception e) {
            Log.d("gazetteer: " + e);
        }
    }

    /**
     * Garantia de conteúdo: se nada no raio tem fato histórico ainda, busca os
     * pontos da Wikipédia do raio e completa o primeiro que tiver história.
     */
    static void garantirFatoHistorico(Context ctx, Banco bd, double lat, double lon, int raio) {
        try {
            for (Banco.Lugar l : bd.proximos(lat, lon, raio, 40)) {
                if (l.fatos != null && !l.fatos.isEmpty()) return;
            }
            List<Fontes.Disp> wiki = Fontes.buscarWikipedia(lat, lon, raio);
            int feitos = 0;
            for (Fontes.Disp d : wiki) {
                if (feitos >= 3) break;
                Banco.Lugar l = bd.porChave(d.chave);
                if (l == null) continue;
                Coletor.coletar(ctx, l);
                Banco.Lugar depois = bd.porChave(l.chave);
                if (depois != null && depois.fatos != null && !depois.fatos.isEmpty()) feitos++;
            }
        } catch (Exception e) {
            Log.d("garantir fato: " + e);
        }
    }

    /** Baixa só o resumo dos pontos até a tolerância — deixa a próxima rua já pronta. */
    private static void preencherPerto(Context ctx, Banco bd, double lat, double lon) {
        try {
            List<Fontes.Disp> longe = Fontes.buscarWikipedia(lat, lon, Prefs.de(ctx).tolerancia());
            int n = 0;
            for (Fontes.Disp d : longe) {
                if (n >= 8) break;
                Banco.Lugar l = new Banco.Lugar();
                l.chave = d.chave;
                l.kind = "wiki";
                l.titulo = d.name;
                l.lat = d.lat;
                l.lon = d.lon;
                l.metros = d.distancia;
                l.forca = d.forca;
                bd.salvarBase(l);
                Banco.Lugar s = bd.porChave(d.chave);
                if (s == null) continue;
                if (s.resumo != null && !s.resumo.isEmpty()) continue;
                if (d.kind != null && d.kind.equals("bairro")) continue;
                // Filtro: só vale a pena se for turístico/histórico
                Fontes.Artigo a = Fontes.artigo(d.name);
                if (a.resumo == null || a.resumo.isEmpty()) continue;
                bd.atualizarCampo(s.chave, "resumo", a.resumo);
                bd.atualizarCampo(s.chave, "tipo", "Ponto de interesse");
                if (a.imagem != null) bd.atualizarCampo(s.chave, "foto", a.imagem);
                n++;
            }
        } catch (Exception e) {
            Log.d("preencher perto" + ": " + e);
        }
    }

    /** Baixa as fotos que faltam no aparelho (para abrir na hora, sem internet). */
    static void baixarFotos(Context ctx, List<Banco.Lugar> lugares) {
        for (Banco.Lugar l : lugares) {
            if (l.foto == null || l.foto.isEmpty()) continue;
            String url = l.foto;
            new Thread(() -> {
                Bitmap b = Avisos.baixarFoto(url);
                guardarFoto(url, b);
            }, "foto").start();
        }
    }

}
