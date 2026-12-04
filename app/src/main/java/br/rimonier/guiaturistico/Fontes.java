package br.rimonier.guiaturistico;

import android.content.Context;
import android.location.Location;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Camada de dados: fala com a Wikipédia, Wikimedia Commons (via Wikidata) e
 * OpenStreetMap (Overpass) e monta o "pacote do lugar" que fica salvo no banco
 * local. É este pacote que permite mostrar a história na hora, sem pesquisar
 * quando o usuário chega no local.
 */
public final class Fontes {

    private Fontes() {}

    private static final String UA = "GuiaTuristico/1.0 (app Android; contato: rimonier)";

    /** Tipos que só aparecem quando o botão "Facilidades" está ligado. */
    private static final java.util.regex.Pattern FACILIDADE =
            java.util.regex.Pattern.compile("^(restaurant|fast_food|fuel|pharmacy|marketplace)$");

    /** Baixamos no máximo esta quantidade de textos completos por varredura. */
    public static final int MAX_TEXTO_COMPLETO = 12;
    /** Quantos artigos da Wikipédia guardamos como "pontos" por varredura. */
    public static final int MAX_WIKI = 25;

    /** ------------------------------------------------------------------ */
    /** Disparo ------------------------------------------------------------------ */
    /** ------------------------------------------------------------------ */

    static final class Disp {
        String kind;
        String chave;
        String name;
        double lat, lon;
        double distancia;
        /** Força para priorizar quando dois lugares empatarem. */
        double forca;
        String extra;
        String extraNome;
        String nomePorQid;
    }

    static Disp disp(String kind, String chave, String name, double lat, double lon, double distancia, double forca) {
        Disp d = new Disp();
        d.kind = kind;
        d.chave = chave;
        d.name = name;
        d.lat = lat;
        d.lon = lon;
        d.distancia = distancia;
        d.forca = forca;
        return d;
    }

    /** ------------------------------------------------------------------ */
    /** Busca por raio ---------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    static List<Disp> buscarWikipedia(double lat, double lon, int raio) {
        List<Disp> out = new ArrayList<>();
        try {
            String url = "https://pt.wikipedia.org/w/api.php?action=query&list=geosearch"
                    + "&gscoord=" + lat + "%7C" + lon
                    + "&gsradius=" + raio
                    + "&gslimit=" + MAX_WIKI
                    + "&gsnamespace=0&format=json&formatversion=2";
            JSONObject o = httpJson(url);
            org.json.JSONArray arr = o.getJSONObject("query").getJSONArray("geosearch");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.getJSONObject(i);
                String titulo = x.getString("title");
                double d = x.optDouble("dist", 9999);
                int pageid = x.optInt("pageid", 0);
                double forca = 1.0 + Math.max(0, 500 - d) / 500.0;
                out.add(disp("wiki", "wiki:" + pageid + ":" + titulo + ":" + lat + ":" + lon,
                        titulo, x.getDouble("lat"), x.getDouble("lon"), d, forca));
            }
        } catch (Exception e) {
            Log.d("wikipedia geosearch" + ": " + e);
        }
        return out;
    }

    /** Consulta o Overpass só com os pontos históricos (facilidades desligadas). */
    static List<Disp> buscarOverpass(double lat, double lon) {
        return buscarOverpass(lat, lon, false, 500);
    }

    /**
     * Consulta o Overpass. Com {@code facilidades = true} traz também restaurante,
     * posto de combustível, farmácia e mercado — que ficam escondidos até o
     * usuário pedir (botão "Facilidades").
     */
    static List<Disp> buscarOverpass(double lat, double lon, boolean facilidades, int raio) {
        Set<String> chaves = new HashSet<>();
        List<Disp> out = new ArrayList<>();
        try {
            String q = "[out:json][timeout:60];"
                    + "(way(around:500," + lat + "," + lon + ")[\"highway\"][\"name\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"place\"];"
                    + "relation(around:" + raio + "," + lat + "," + lon + ")[\"place\"];"
                    + "node(around:" + raio + "," + lat + "," + lon + ")[\"place\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"tourism\"];"
                    + "node(around:" + raio + "," + lat + "," + lon + ")[\"tourism\"];"
                    + "relation(around:" + raio + "," + lat + "," + lon + ")[\"tourism\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"historic\"];"
                    + "node(around:" + raio + "," + lat + "," + lon + ")[\"historic\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"leisure\"=\"park\"][\"name\"];"
                    + "relation(around:" + raio + "," + lat + "," + lon + ")[\"leisure\"=\"park\"][\"name\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"heritage\"];"
                    + "relation(around:" + raio + "," + lat + "," + lon + ")[\"heritage\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"amenity\"=\"theatre\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"amenity\"~\"^(museum|university|college|school)\"][\"name\"];"
                    + "node(around:" + raio + "," + lat + "," + lon + ")[\"amenity\"~\"^(museum|university|college)\"][\"name\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"railway\"];"
                    + "node(around:" + raio + "," + lat + "," + lon + ")[\"railway\"~\"^(station|halt)\"][\"name\"];"
                    + "node(around:" + raio + "," + lat + "," + lon + ")[\"military\"][\"name\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"military\"][\"name\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"building\"=\"yes\"][\"name\"][\"wikidata\"];"
                    + "way(around:" + raio + "," + lat + "," + lon + ")[\"amenity\"=\"place_of_worship\"][\"heritage\"];"
                    // Pontos turísticos de verdade: atração, museu, mirante, galeria,
                    // parque, jardim, centro de arte e shopping.
                    + "nwr(around:" + raio + "," + lat + "," + lon + ")[\"tourism\"~\"attraction|museum|viewpoint|gallery|artwork\"][\"name\"];"
                    + "nwr(around:" + raio + "," + lat + "," + lon + ")[\"leisure\"~\"park|garden\"][\"name\"];"
                    + "nwr(around:" + raio + "," + lat + "," + lon + ")[\"shop\"=\"mall\"][\"name\"];"
                    + "nwr(around:" + raio + "," + lat + "," + lon + ")[\"amenity\"=\"arts_centre\"][\"name\"];"
                    + (facilidades
                        ? "node(around:" + raio + "," + lat + "," + lon + ")[\"amenity\"~\"^(restaurant|fast_food|fuel|pharmacy|marketplace)\"][\"name\"];"
                          + "way(around:" + raio + "," + lat + "," + lon + ")[\"amenity\"~\"^(restaurant|fast_food|fuel|pharmacy|marketplace)\"][\"name\"];"
                          + "node(around:" + raio + "," + lat + "," + lon + ")[\"shop\"~\"^(supermarket|convenience)\"][\"name\"];"
                          + "way(around:" + raio + "," + lat + "," + lon + ")[\"shop\"~\"^(supermarket|convenience)\"][\"name\"];"
                        : "")
                    + ");out tags center;";
            JSONObject o = overpass(q);
            org.json.JSONArray els = o.getJSONArray("elements");

            // primeiras passadas: ruas e categorias (chave -> modo)
            Map<String, String> viaModo = new HashMap<>();
            for (int i = 0; i < els.length(); i++) {
                JSONObject e = els.getJSONObject(i);
                JSONObject t = e.optJSONObject("tags");
                if (t == null) continue;
                String name = t.optString("name", "").trim();
                if (name.isEmpty()) continue;

                // Latitude/longitude do elemento
                double[] pos = elementoPos(e, t);
                if (pos == null) continue;
                double d = distancia(lat, lon, pos[0], pos[1]);
                if (d > 600) continue;

                if (t.has("highway")) {
                    String modo = t.optString("highway", "");
                    if (!"platform".equals(modo)) {
                        String nomeVia = normalizarVia(name);
                        String chave = "via:" + nomeVia + ":" + lat + ":" + lon;
                        if (!chaves.contains(chave)) {
                            String anterior = viaModo.get(nomeVia);
                            // se já apareceu outra vez, é rua longa/relevante
                            if (anterior != null) {
                                chaves.add(chave);
                                for (int k = out.size() - 1; k >= 0; k--) {
                                    Disp x = out.get(k);
                                    if (x.chave.startsWith("via:" + nomeVia + ":")) {
                                        x.forca += 1.0;
                                        break;
                                    }
                                }
                            } else {
                                viaModo.put(nomeVia, modo);
                                chaves.add(chave);
                                out.add(disp("via", chave, nomeVia, pos[0], pos[1], d,
                                        forcaVia(modo) + (name.startsWith("Avenida") ? 0.6
                                                : name.startsWith("Praça") ? 0.4 : 0)));
                            }
                        }
                    }
                    continue;
                }

                String kind = null;
                String chavePrefixo = null;
                if (t.has("place")) {
                    String p = t.optString("place", "");
                    if (p.equals("suburb") || p.equals("neighbourhood") || p.equals("quarter")) {
                        kind = "bairro";
                    } else if (p.equals("square") || p.equals("plaza")) {
                        kind = "praca";
                    } else {
                        continue;
                    }
                    chavePrefixo = "osm";
                } else if (t.has("tourism")) {
                    String tur = t.optString("tourism", "");
                    if ("viewpoint".equals(tur)) kind = "mirante";
                    else if ("gallery".equals(tur)) kind = "galeria";
                    else kind = "atracao";
                    chavePrefixo = "osm";
                } else if (t.has("historic")) {
                    kind = "historico";
                    chavePrefixo = "osm";
                } else if ("park".equals(t.optString("leisure", ""))
                        || "garden".equals(t.optString("leisure", ""))) {
                    kind = "parque";
                    chavePrefixo = "osm";
                } else if ("mall".equals(t.optString("shop", ""))) {
                    kind = "shopping";
                    chavePrefixo = "osm";
                } else if ("arts_centre".equals(t.optString("amenity", ""))) {
                    kind = "galeria";
                    chavePrefixo = "osm";
                } else if (t.has("heritage")) {
                    kind = "patrimonio";
                    chavePrefixo = "osm";
                } else if (t.has("amenity") && FACILIDADE.matcher(t.optString("amenity", "")).find()) {
                    if (!facilidades) continue;
                    kind = "facilidade";
                    chavePrefixo = "fac";
                } else if (t.has("shop") && t.optString("shop", "").matches("supermarket|convenience")) {
                    if (!facilidades) continue;
                    kind = "facilidade";
                    chavePrefixo = "fac";
                } else if ("theatre".equals(t.optString("amenity", ""))) {
                    kind = "teatro";
                    chavePrefixo = "osm";
                } else if ("museum".equals(t.optString("amenity", ""))) {
                    kind = "museu";
                    chavePrefixo = "osm";
                } else if ("university".equals(t.optString("amenity", ""))
                        || "college".equals(t.optString("amenity", ""))
                        || "school".equals(t.optString("amenity", ""))) {
                    kind = "faculdade";
                    chavePrefixo = "osm";
                } else if (t.has("railway")) {
                    String r = t.optString("railway", "");
                    if (!"station".equals(r) && !"halt".equals(r)) continue;
                    kind = "estacao";
                    chavePrefixo = "osm";
                } else if (t.has("military")) {
                    kind = "quartel";
                    chavePrefixo = "osm";
                } else if (t.has("building") && t.has("name") && t.has("wikidata")) {
                    // prédio com verbete próprio: quase sempre tem história
                    kind = "historico";
                    chavePrefixo = "osm";
                } else {
                    continue;
                }

                String chave = chavePrefixo + ":" + (kind.equals("bairro") ? "bairro:" : "")
                        + normalizarVia(name) + ":" + lat + ":" + lon;
                if (chaves.contains(chave)) continue;
                chaves.add(chave);
                double forca = forcaKind(kind, d, t);
                out.add(disp(kind, chave, name, pos[0], pos[1], d, forca));
            }
        } catch (Exception e) {
            Log.d("overpass" + ": " + e);
        }
        return out;
    }

    /** Cidade, bairro e o que mais contém o ponto. */
    static Map<String, Disp> buscarLugarConteiner(double lat, double lon) {
        Map<String, Disp> out = new LinkedHashMap<>();
        try {
            String q = "[out:json][timeout:60];is_in(" + lat + "," + lon + ");out ids tags;";
            JSONObject o = overpass(q);
            org.json.JSONArray els = o.getJSONArray("elements");
            Disp municipio = null, bairro = null, uf = null;
            for (int i = 0; i < els.length(); i++) {
                JSONObject e = els.getJSONObject(i);
                JSONObject t = e.optJSONObject("tags");
                if (t == null) continue;
                String name = t.optString("name", "").trim();
                if (name.isEmpty()) continue;
                String al = t.optString("admin_level", "");
                if ("8".equals(al) && municipio == null) {
                    String wd = t.optString("wikidata", "");
                    municipio = disp("cidade", "cidade:admin8:" + name,
                            name, lat, lon, 0, wd.isEmpty() ? 6.0 : 7.0);
                } else if ("4".equals(al) && uf == null && t.optString("boundary", "").equals("administrative")) {
                    uf = disp("estado", "estado:" + name, name, lat, lon, 0, 1.0);
                } else if (("suburb".equals(t.optString("place", "")) || "9".equals(al)) && bairro == null) {
                    bairro = disp("bairro", "bairro:" + name, name, lat, lon, 0, 5.0);
                }
            }
            if (municipio != null) out.put("cidade", municipio);
            if (bairro != null) out.put("bairro", bairro);
            if (uf != null) out.put("estado", uf);
        } catch (Exception e) {
            Log.d("overpass is_in" + ": " + e);
        }
        return out;
    }

    private static double[] elementoPos(JSONObject e, JSONObject t) {
        try {
            if (e.has("lat") && e.has("lon")) {
                return new double[]{e.getDouble("lat"), e.getDouble("lon")};
            }
            JSONObject c = e.optJSONObject("center");
            if (c != null) return new double[]{c.getDouble("lat"), c.getDouble("lon")};
            JSONObject b = e.optJSONObject("bounds");
            if (b != null) {
                return new double[]{
                        (b.getDouble("minlat") + b.getDouble("maxlat")) / 2.0,
                        (b.getDouble("minlon") + b.getDouble("maxlon")) / 2.0};
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static double forcaVia(String modo) {
        switch (modo) {
            case "motorway": return 2.0;
            case "trunk": return 1.8;
            case "primary": return 1.6;
            case "secondary": return 1.2;
            case "tertiary": return 0.9;
            case "pedestrian": return 0.8;
            case "footway": return 0.2;
            case "steps": return 0.2;
            case "service": return 0.2;
            default: return 0.5;
        }
    }

    private static double forcaKind(String kind, double d, JSONObject t) {
        double f;
        switch (kind) {
            case "bairro": f = 4.5; break;
            case "praca": f = 2.2; break;
            case "historico": f = 3.0; break;
            case "patrimonio": f = 3.0; break;
            case "parque": f = 2.0; break;
            case "atracao": f = 2.4; break;
            case "museu": f = 2.8; break;
            case "teatro": f = 2.3; break;
            case "estacao": f = 2.6; break;
            case "quartel": f = 2.7; break;
            case "faculdade": f = 2.5; break;
            case "facilidade": f = 0.3; break;
            case "mirante": f = 3.0; break;
            case "galeria": f = 2.4; break;
            case "shopping": f = 1.8; break;
            default: f = 1.0;
        }
        if (kind.equals("bairro")) {
            String p = t.optString("place", "");
            if (p.equals("suburb")) f += 1.2;
        }
        if (!t.optString("wikidata", "").isEmpty()) f += 1.5;
        if (!t.optString("heritage", "").isEmpty()) f += 1.0;
        if (t.optString("historic", "").equals("monument")) f += 0.5;
        if (t.optString("tourism", "").equals("attraction")) f += 0.3;
        f += Math.max(0, 500 - d) / 500.0;
        return f;
    }

    // Filtro de relevância: ruas miúdas não interrompem a viagem
    static boolean viaRelevante(Disp d) {
        if (!d.kind.equals("via")) return true;
        String n = d.name;
        if (n.startsWith("Avenida") || n.startsWith("Praça") || n.startsWith("Praca")
                || n.startsWith("Alameda") || n.startsWith("Largo") || n.startsWith("Viaduto")
                || n.startsWith("Parque") || n.startsWith("Estrada") || n.startsWith("Aeroporto")) {
            return true;
        }
        return d.forca >= 1.7;
    }

    static String normalizarVia(String nome) {
        String n = nome.trim();
        // ruas com sentidos separados costumam vir como "Avenida X" e "Avenida X, sentido ..."
        return n.replaceAll(",_\\d+$", "").trim();
    }

    static double distancia(double lat1, double lon1, double lat2, double lon2) {
        float[] r = new float[1];
        Location.distanceBetween(lat1, lon1, lat2, lon2, r);
        return r[0];
    }

    /** ------------------------------------------------------------------ */
    /** Wikidata: identificação, foto, Commons, patrimônio, data/morada --- */
    /** ------------------------------------------------------------------ */

    static final class Wikic {
        String qid;
        String tituloPt;
        String tituloEn;
        double lat = Double.NaN, lon = Double.NaN;
        long dataFundacao;
        String categoriaCommons;
        String imagem;
        /** Ligado a (P793) — evento historicamente associado. */
        String ligadoA;
        /** Página sobre (P921) — assunto principal do evento. */
        String sobre;
        String descricaoPt;
        String localizacao;     // P131
        String pais;            // P17
        String patrimonio;      // P1435
        String codigoPatrimonio; // P1600 (patrimônio nacional, IPHAN) / P1435
        String monumentoPatrimonial; // P1459/P1249?
        String morada;          // P6375 / P969
    }

    static Map<String, Wikic> wikidataPorIds(Set<String> qids) {
        Map<String, Wikic> out = new HashMap<>();
        if (qids.isEmpty()) return out;
        try {
            List<String> lista = new ArrayList<>(qids);
            for (int ini = 0; ini < lista.size(); ini += 45) {
                List<String> parte = lista.subList(ini, Math.min(ini + 45, lista.size()));
                JSONObject o = wikidataPorId(String.join("|", parte));
                lerEntidades(o, out);
            }
            // resolver P131 e P17 (rótulos curtos)
            Set<String> rel = new HashSet<>();
            for (Wikic w : out.values()) {
                if (w.localizacao != null) rel.add(w.localizacao);
                if (w.pais != null) rel.add(w.pais);
            }
            if (!rel.isEmpty()) {
                Map<String, Wikic> tmp = new HashMap<>();
                List<String> lista2 = new ArrayList<>(rel);
                for (int ini = 0; ini < lista2.size(); ini += 45) {
                    List<String> parte = lista2.subList(ini, Math.min(ini + 45, lista2.size()));
                    JSONObject o = wikidataPorId(String.join("|", parte));
                    lerEntidades(o, tmp);
                }
                for (Wikic w : out.values()) {
                    if (w.localizacao != null && tmp.containsKey(w.localizacao)) {
                        w.localizacao = tmp.get(w.localizacao).tituloPt;
                    }
                    if (w.pais != null && tmp.containsKey(w.pais)) {
                        w.pais = tmp.get(w.pais).tituloPt;
                    }
                }
            }
        } catch (Exception e) {
            Log.d("wikidata" + ": " + e);
        }
        return out;
    }

    /** Busca o QID de um título da Wikipédia em português. */
    static String qidPorTitulo(String titulo) {
        for (String site : new String[]{"ptwiki", "enwiki"}) {
            try {
                String url = "https://www.wikidata.org/w/api.php?action=wbgetentities&sites=" + site
                        + "&titles=" + URLEncoder.encode(titulo, "UTF-8")
                        + "&props=sitelinks|labels|descriptions|claims&languages=pt|en&format=json&formatversion=2";
                JSONObject o = httpJson(url);
                org.json.JSONArray e = o.getJSONArray("entities");
                if (e.length() > 0) {
                    JSONObject ent = e.getJSONObject(0);
                    String id = ent.optString("id", "");
                    if (id.startsWith("Q")) return id;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static JSONObject wikidataPorId(String ids) throws Exception {
        String url = "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=" + ids
                + "&props=labels|descriptions|sitelinks|claims&languages=pt|en"
                + "&sitefilter=ptwiki|enwiki|commonswiki&format=json&formatversion=2";
        return httpJson(url);
    }

    private static void lerEntidades(JSONObject o, Map<String, Wikic> out) {
        try {
            org.json.JSONArray ents = o.getJSONArray("entities");
            for (int i = 0; i < ents.length(); i++) {
                JSONObject e = ents.getJSONObject(i);
                String id = e.optString("id", "");
                if (!id.startsWith("Q")) continue;
                Wikic w = new Wikic();
                w.qid = id;
                JSONObject labels = e.optJSONObject("labels");
                JSONObject desc = e.optJSONObject("descriptions");
                if (labels != null) {
                    w.tituloPt = ptValue(labels);
                    w.tituloEn = enValue(labels);
                }
                if (desc != null) w.descricaoPt = ptValue(desc);
                JSONObject sitelinks = e.optJSONObject("sitelinks");
                if (sitelinks != null) {
                    JSONObject pt = sitelinks.optJSONObject("ptwiki");
                    JSONObject en = sitelinks.optJSONObject("enwiki");
                    JSONObject commons = sitelinks.optJSONObject("commonswiki");
                    if (pt != null) w.tituloPt = pt.optString("title", w.tituloPt);
                    if (en != null) w.tituloEn = en.optString("title", w.tituloEn);
                    if (commons != null) w.categoriaCommons = commons.optString("title", null);
                }
                JSONObject claims = e.optJSONObject("claims");
                if (claims != null) {
                    JSONObject p625 = primeiraDeclaracao(claims, "P625");
                    if (p625 != null) {
                        JSONObject v = p625.optJSONObject("mainsnak") != null
                                ? p625.getJSONObject("mainsnak").optJSONObject("datavalue") : null;
                        if (v != null) {
                            JSONObject val = v.optJSONObject("value");
                            if (val != null) {
                                w.lat = val.optDouble("latitude", Double.NaN);
                                w.lon = val.optDouble("longitude", Double.NaN);
                            }
                        }
                    }
                    JSONObject p571 = primeiraDeclaracao(claims, "P571");
                    if (p571 == null) p571 = primeiraDeclaracao(claims, "P1249");
                    if (p571 != null) w.dataFundacao = lerAno(p571);
                    w.localizacao = referencia(claims, "P131");
                    w.pais = referencia(claims, "P17");
                    w.patrimonio = referencia(claims, "P1435");
                    w.imagem = textoDeclaracao(claims, "P18");
                    w.ligadoA = referencia(claims, "P793");
                    w.sobre = referencia(claims, "P921");
                    w.morada = textoDeclaracao(claims, "P6375");
                    if (w.morada == null) w.morada = textoDeclaracao(claims, "P969");
                    String codigo = textoDeclaracao(claims, "P1600");
                    if (codigo == null) codigo = textoDeclaracao(claims, "P2815");
                    w.codigoPatrimonio = codigo;
                }
                out.put(id, w);
            }
        } catch (Exception e) {
            Log.d("wikidata ler" + ": " + e);
        }
    }

    private static String ptValue(JSONObject labels) {
        JSONObject pt = labels.optJSONObject("pt");
        if (pt != null) return pt.optString("value", null);
        JSONObject br = labels.optJSONObject("pt-br");
        if (br != null) return br.optString("value", null);
        return null;
    }

    private static String enValue(JSONObject labels) {
        JSONObject en = labels.optJSONObject("en");
        if (en != null) return en.optString("value", null);
        return null;
    }

    private static JSONObject primeiraDeclaracao(JSONObject claims, String prop) {
        org.json.JSONArray arr = claims.optJSONArray(prop);
        if (arr == null || arr.length() == 0) return null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            if (s != null && !s.optJSONObject("mainsnak").optString("snaktype", "").equals("novalue")) {
                return s;
            }
        }
        return null;
    }

    private static String referencia(JSONObject claims, String prop) {
        JSONObject s = primeiraDeclaracao(claims, prop);
        if (s == null) return null;
        JSONObject ms = s.optJSONObject("mainsnak");
        if (ms == null) return null;
        JSONObject v = ms.optJSONObject("datavalue");
        if (v == null) return null;
        JSONObject val = v.optJSONObject("value");
        if (val == null) return null;
        return val.optString("id", null);
    }

    private static String textoDeclaracao(JSONObject claims, String prop) {
        JSONObject s = primeiraDeclaracao(claims, prop);
        if (s == null) return null;
        JSONObject ms = s.optJSONObject("mainsnak");
        if (ms == null) return null;
        JSONObject v = ms.optJSONObject("datavalue");
        if (v == null) return null;
        Object val = v.opt("value");
        if (val instanceof String) return (String) val;
        if (val instanceof JSONObject) {
            JSONObject o = (JSONObject) val;
            if (o.has("text")) return o.optString("text", null);
        }
        return null;
    }

    private static long lerAno(JSONObject s) {
        try {
            JSONObject v = s.getJSONObject("mainsnak").getJSONObject("datavalue");
            JSONObject t = v.getJSONObject("value");
            String tempo = t.optString("time", "");
            // +1891-12-08T00:00:00Z
            if (tempo.matches("^[+-]\\d{4,}.*")) {
                String ano = tempo.substring(0, 5).replace("+", "");
                return Long.parseLong(ano);
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    /** ------------------------------------------------------------------ */
    /** Wikipédia: texto e foto ------------------------------------------- */
    /** ------------------------------------------------------------------ */

    static final class Artigo {
        String titulo;
        String resumo;
        String texto;
        String imagem;
        int pageid;
        long bytes;
        String tituloReal;
    }

    /** Resumo + texto limpo (intro + "História") de um artigo. */
    static Artigo artigo(String titulo) {
        Artigo a = new Artigo();
        try {
            String url = "https://pt.wikipedia.org/w/api.php?action=query&prop=extracts|pageimages|info"
                    + "&exchars=1400&explaintext=1&piprop=thumbnail&pithumbsize=900"
                    + "&inprop=url&redirects=1&format=json&formatversion=2&titles="
                    + URLEncoder.encode(titulo, "UTF-8");
            JSONObject o = httpJson(url);
            org.json.JSONArray pages = o.getJSONObject("query").getJSONArray("pages");
            if (pages.length() == 0) return a;
            JSONObject p = pages.getJSONObject(0);
            a.pageid = p.optInt("pageid", 0);
            a.titulo = p.optString("title", titulo);
            a.resumo = limpar(p.optString("extract", ""));
            JSONObject th = p.optJSONObject("thumbnail");
            if (th != null) a.imagem = th.optString("source", null);
            a.bytes = p.optLong("length", 0);
        } catch (Exception e) {
            Log.d("wiki artigo " + titulo, e);
        }
        if (a.resumo == null) a.resumo = "";
        a.texto = textoHistoria(a.titulo);
        return a;
    }

    private static final java.util.regex.Pattern DESAMBIG_TITULO =
            java.util.regex.Pattern.compile("\\((desambiguação|desambiguacao)\\)", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern DESAMBIG_TEXTO =
            java.util.regex.Pattern.compile("(pode referir-se a|pode se referir a|página de desambiguação|"
                    + "desambiguação|significados distintos|também pode designar|é o nome de vários|"
                    + "pode significar)", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** O artigo é uma página de desambiguação (lista de significados)? */
    static boolean ehDesambiguacao(String titulo, String resumo, String descricao) {
        if (titulo != null && DESAMBIG_TITULO.matcher(titulo).find()) return true;
        String t = (resumo == null ? "" : resumo) + " " + (descricao == null ? "" : descricao);
        if (t.length() > 900) t = t.substring(0, 900);
        return DESAMBIG_TEXTO.matcher(t).find();
    }

    /**
     * Alternativa para quando o nome cai numa desambiguação: procura na Wikipédia
     * a versão que tem relação com a região onde a pessoa está (bairro/cidade).
     */
    static String tituloAlternativo(String nome, String regiao, double lat, double lon) {
        try {
            String base = nome == null ? "" : nome.trim();
            if (base.isEmpty()) return null;
            if (regiao != null && !regiao.trim().isEmpty()) {
                String[] tentativas = {
                        base + " (" + regiao + ")",
                        base + " (" + regiao + ", " + regiao + ")",
                        base + " (bairro)",
                        base + " (" + regiao + ")"
                };
                for (String t : tentativas) {
                    String url = "https://pt.wikipedia.org/w/api.php?action=query&prop=extracts&exchars=200"
                            + "&explaintext=1&redirects=1&format=json&formatversion=2&titles="
                            + java.net.URLEncoder.encode(t, "UTF-8");
                    JSONObject o = httpJson(url);
                    JSONObject pg = o.getJSONObject("query").getJSONArray("pages").getJSONObject(0);
                    String tit = pg.optString("title", "");
                    String exc = pg.optString("extract", "");
                    if (tit.isEmpty() || exc.isEmpty() || pg.optBoolean("missing", false)) continue;
                    if (ehDesambiguacao(tit, exc, null)) continue;
                    if (regiao != null && !exc.toLowerCase(java.util.Locale.ROOT)
                            .contains(regiao.toLowerCase(java.util.Locale.ROOT)) && lat == 0) continue;
                    return tit;
                }
            }
            // Sem região: pega o artigo de mesmo nome mais próximo pelo mapa
            List<Disp> perto = buscarWikipedia(lat, lon, 30000);
            for (Disp d : perto) {
                if (d.name.toLowerCase(java.util.Locale.ROOT)
                        .startsWith(base.toLowerCase(java.util.Locale.ROOT))) {
                    return d.name;
                }
            }
        } catch (Exception e) {
            Log.d("desambiguacao: " + e);
        }
        return null;
    }

    /** Texto limpo de seções de história/cultura do artigo. */
    private static String textoHistoria(String titulo) {
        try {
            String url = "https://pt.wikipedia.org/w/api.php?action=parse&prop=sections&page="
                    + URLEncoder.encode(titulo, "UTF-8") + "&format=json&formatversion=2&redirects=1";
            JSONObject o = httpJson(url);
            org.json.JSONArray secs = o.getJSONObject("parse").getJSONArray("sections");
            List<Integer> escolhidas = new ArrayList<>();
            for (int i = 0; i < secs.length(); i++) {
                JSONObject s = secs.getJSONObject(i);
                if (s.optInt("toclevel", 9) > 2) continue;
                String nome = s.optString("line", "").toLowerCase(Locale.ROOT);
                if (nome.contains("histór") || nome.contains("histór") || nome.contains("origens")
                        || nome.contains("história") || nome.contains("historia")) {
                    escolhidas.add(s.optInt("index", 0));
                    if (escolhidas.size() >= 2) break;
                }
            }
            StringBuilder sb = new StringBuilder();
            for (int idx : escolhidas) {
                String u2 = "https://pt.wikipedia.org/w/api.php?action=parse&prop=text&section=" + idx
                        + "&page=" + URLEncoder.encode(titulo, "UTF-8")
                        + "&format=json&formatversion=2&redirects=1&disablelimitreport=1";
                JSONObject o2 = httpJson(u2);
                String html = o2.getJSONObject("parse").optString("text", "");
                String texto = htmlParaTexto(html);
                if (!texto.isEmpty()) {
                    sb.append(texto).append("\n\n");
                }
            }
            return sb.toString().trim();
        } catch (Exception e) {
            Log.d("wiki historia " + titulo, e);
            return "";
        }
    }

    /** Corta no fim de uma frase, para não mostrar texto pela metade. */
    static String recortar(String texto, int limite) {
        if (texto == null) return "";
        if (texto.length() <= limite) return texto;
        int corte = texto.lastIndexOf(". ", limite);
        if (corte < limite / 2) corte = limite;
        return texto.substring(0, corte + 1).trim();
    }

    static String htmlParaTexto(String html) {
        if (html == null) return "";
        String t = html;
        t = t.replaceAll("(?s)<style.*?</style>", " ");
        t = t.replaceAll("(?s)<sup.*?</sup>", " ");
        t = t.replaceAll("(?s)<table.*?</table>", " ");
        t = t.replaceAll("(?s)<div class=\"[^\"]*(navbox|hatnote|thumbcaption|reference)[^\"]*.*?</div>", " ");
        t = t.replaceAll("<br\\s*/?>", "\n");
        t = t.replaceAll("(?s)<[^>]+>", " ");
        t = android.text.Html.fromHtml(t, android.text.Html.FROM_HTML_MODE_LEGACY).toString();
        t = t.replace('\u00A0', ' ');
        t = t.replaceAll("[ \\t]+", " ");
        t = t.replaceAll(" ?\n ?", "\n");
        t = t.replaceAll("\n{3,}", "\n\n");
        return t.trim();
    }

    static String limpar(String s) {
        if (s == null) return null;
        String t = s.replace('\u00A0', ' ');
        t = t.replaceAll("\\[\\d+\\]", "");
        t = t.replaceAll("[ \\t]+", " ");
        return t.trim();
    }

    /** Título do artigo da Wikipédia em português para um QID (ou null). */
    static String tituloParaQid(String qid) {
        try {
            String url = "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=" + qid
                    + "&props=sitelinks&sitefilter=ptwiki&format=json&formatversion=2";
            JSONObject o = httpJson(url);
            org.json.JSONObject e = o.getJSONArray("entities").getJSONObject(0);
            JSONObject sl = e.optJSONObject("sitelinks");
            if (sl != null) {
                JSONObject pt = sl.optJSONObject("ptwiki");
                if (pt != null) return pt.optString("title", null);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // Guarda o endereço do arquivo da foto no Commons (para a tela).
    static String fotoCommons(String qid) {
        try {
            String url = "https://www.wikidata.org/w/api.php?action=wbgetclaims&entity=" + qid
                    + "&property=P18&format=json";
            JSONObject o = httpJson(url);
            org.json.JSONArray arr = o.getJSONObject("claims").optJSONArray("P18");
            if (arr == null || arr.length() == 0) return null;
            String arquivo = arr.getJSONObject(0).getJSONObject("mainsnak")
                    .getJSONObject("datavalue").optString("value", "");
            if (arquivo.isEmpty()) return null;
            String u2 = "https://commons.wikimedia.org/w/api.php?action=query&titles=File:"
                    + URLEncoder.encode(arquivo.replace(' ', '_'), "UTF-8")
                    + "&prop=imageinfo&iiprop=url&iiurlwidth=1000&format=json&formatversion=2";
            JSONObject o2 = httpJson(u2);
            JSONObject p = o2.getJSONObject("query").getJSONArray("pages").getJSONObject(0);
            org.json.JSONArray ii = p.optJSONArray("imageinfo");
            if (ii != null && ii.length() > 0) {
                return ii.getJSONObject(0).optString("thumburl",
                        ii.getJSONObject(0).optString("url", null));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** ------------------------------------------------------------------ */
    /** Wikimedia Commons: fotos por categoria do artigo ------------------ */
    /** ------------------------------------------------------------------ */

    static List<String> fotosCommons(String categoria, int quantas) {
        List<String> urls = new ArrayList<>();
        if (categoria == null || categoria.isEmpty()) return urls;
        try {
            String titulo = categoria.startsWith("Category:") ? categoria : "Category:" + categoria;
            String url = "https://commons.wikimedia.org/w/api.php?action=query&generator=categorymembers"
                    + "&gcmtitle=" + URLEncoder.encode(titulo, "UTF-8")
                    + "&gcmtype=file&gcmlimit=" + (quantas * 2)
                    + "&prop=imageinfo&iiprop=url&iiurlwidth=1000&format=json&formatversion=2";
            JSONObject o = httpJson(url);
            JSONObject q = o.optJSONObject("query");
            if (q == null) return urls;
            org.json.JSONArray pages = q.optJSONArray("pages");
            if (pages == null) return urls;
            for (int i = 0; i < pages.length() && urls.size() < quantas * 4; i++) {
                JSONObject p = pages.getJSONObject(i);
                String t = p.optString("title", "");
                if (t.toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png)$")) {
                    // Muitas fotos entram por engano num tema; a própria categoria já é curada.
                    org.json.JSONArray ii = p.optJSONArray("imageinfo");
                    if (ii != null && ii.length() > 0) {
                        String u = ii.getJSONObject(0).optString("thumburl",
                                ii.getJSONObject(0).optString("url", ""));
                        if (u.startsWith("http")) urls.add(u);
                    }
                }
            }
        } catch (Exception e) {
            Log.d("commons" + ": " + e);
        }
        return urls;
    }

    /** ------------------------------------------------------------------ */
    /** IBGE -------------------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    /** Situa o município (nome oficial) e a UF, a partir do nome achado no OSM. */
    static String ibgeMunicipio(String nome, String uf) {
        try {
            String url = "https://servicodados.ibge.gov.br/api/v1/localidades/municipios?view=nivelado";
            String raw = httpTexto(url);
            // resposta grande; buscamos exato
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.getJSONObject(i);
                if (m.optString("municipio-nome", "").equalsIgnoreCase(nome)) {
                    if (uf == null || uf.isEmpty() || m.optString("UF-sigla", "").equalsIgnoreCase(uf)) {
                        return m.optString("municipio-nome") + " (" + m.optString("UF-sigla") + ") — "
                                + m.optString("mesorregiao-nome", "");
                    }
                }
            }
        } catch (Exception e) {
            Log.d("ibge" + ": " + e);
        }
        return null;
    }



    /** Cria um ponto genérico (usado pela busca). */
    static Disp dispPublico(String nome, double lat, double lon) {
        return disp("atracao", "busca:" + nome + ":" + lat + ":" + lon, nome, lat, lon, 0, 4.0);
    }


    /** ------------------------------------------------------------------ */
    /** Fatos datados: números, anos e nomes de pessoas ------------------- */
    /** ------------------------------------------------------------------ */

    static final class Fato {
        long ano;
        long dia;       // AAAAMMDD quando existe
        int forca;
        String frase;
        String fonte;

        /** Formato guardado no banco: FORCA|FONTE|FRASE (uma linha por fato). */
        String linha() {
            return forca + "|" + (fonte == null ? "" : fonte.replace("|", "/")) + "|" + frase;
        }

        static Fato deLinha(String linha) {
            if (linha == null) return null;
            String[] p = linha.split("\\|", 3);
            if (p.length < 3) return null;
            Fato f = new Fato();
            try {
                f.forca = Integer.parseInt(p[0]);
            } catch (Exception e) {
                f.forca = 3;
            }
            f.fonte = p[1];
            f.frase = p[2];
            return f;
        }
    }

    private static final java.util.regex.Pattern ANO =
            java.util.regex.Pattern.compile("\\b(1[5-9]\\d\\d|20[0-2]\\d)\\b");

    /** Trechos com ano, número ou nome próprio — o "fato concreto", não a farofa. */
    static List<Fato> extrairFatos(String texto, String fonte, int limite) {
        List<Fato> out = new ArrayList<>();
        if (texto == null || texto.isEmpty()) return out;
        String limpo = texto.replace('\n', ' ').replaceAll("\\s+", " ");
        String[] frases = limpo.split("(?<=[.!?])\\s+");
        for (String f : frases) {
            String fr = f.trim();
            if (fr.length() < 40 || fr.length() > 420) continue;
            java.util.regex.Matcher m = ANO.matcher(fr);
            int achados = 0;
            long primeiroAno = 0;
            while (m.find()) {
                achados++;
                if (primeiroAno == 0) primeiroAno = Long.parseLong(m.group(1));
            }
            int forca = 0;
            if (achados > 0) forca += 3;
            if (achados >= 2) forca += 2;
            if (fr.matches(".*\\b\\d{2,4} (mil|quilômetros|metros|andares|salas|pessoas|milhões)\\b.*")) forca += 1;
            if (fr.toLowerCase(java.util.Locale.ROOT).matches(
                    ".*\\b(primeir[oa]|inaugur(a|ado|ada|ou|ção)|fundad[oa]|constru\u00edd[oa]|projetad[oa]|nasceu|lançad[oa]|atentado)\\w*\\b.*")) forca += 1;
            if (forca < 3) continue;
            Fato fa = new Fato();
            fa.ano = primeiroAno;
            fa.dia = lerDia(fr);
            fa.forca = forca;
            fa.frase = fr;
            fa.fonte = fonte;
            out.add(fa);
            if (out.size() >= limite) break;
        }
        return out;
    }

    /** Dia (AAAAMMDD) quando o texto tem "8 de dezembro de 1891". */
    private static long lerDia(String fr) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\\b(\\d{1,2}) de (janeiro|fevereiro|março|marco|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro) de (\\d{4})\\b",
                java.util.regex.Pattern.CASE_INSENSITIVE).matcher(fr);
        if (!m.find()) return 0;
        int dia = Integer.parseInt(m.group(1));
        int mes = mes(m.group(2));
        int ano = Integer.parseInt(m.group(3));
        return ano * 10000L + mes * 100L + dia;
    }

    private static int mes(String nome) {
        String n = nome.toLowerCase(java.util.Locale.ROOT);
        switch (n) {
            case "janeiro": return 1;
            case "fevereiro": return 2;
            case "março": case "marco": return 3;
            case "abril": return 4;
            case "maio": return 5;
            case "junho": return 6;
            case "julho": return 7;
            case "agosto": return 8;
            case "setembro": return 9;
            case "outubro": return 10;
            case "novembro": return 11;
            default: return 12;
        }
    }

    /** Frases datadas de um artigo de evento (para ligar à rua). */
    static String fraseDoEvento(String titulo) {
        try {
            String url = "https://pt.wikipedia.org/w/api.php?action=query&prop=extracts&exchars=900&explaintext=1"
                    + "&redirects=1&format=json&formatversion=2&titles="
                    + java.net.URLEncoder.encode(titulo, "UTF-8");
            JSONObject o = httpJson(url);
            org.json.JSONArray pages = o.getJSONObject("query").getJSONArray("pages");
            if (pages.length() == 0) return null;
            String txt = pages.getJSONObject(0).optString("extract", "");
            List<Fato> fs = extrairFatos(txt, titulo, 3);
            if (!fs.isEmpty()) return fs.get(0).frase + " (" + titulo + ")";
        } catch (Exception e) {
            Log.d("frase evento: " + e);
        }
        return null;
    }

    /** Eventos ligados ao lugar (P793 associado a / P921 sobre), como títulos de artigos. */
    static List<String> eventosLigados(String qid) {
        List<String> out = new ArrayList<>();
        try {
            String url = "https://www.wikidata.org/w/api.php?action=wbgetclaims&entity=" + qid + "&format=json";
            JSONObject o = httpJson(url);
            JSONObject claims = o.optJSONObject("claims");
            if (claims == null) return out;
            List<String> ids = new ArrayList<>();
            for (String prop : new String[]{"P793", "P921"}) {
                org.json.JSONArray arr = claims.optJSONArray(prop);
                if (arr == null) continue;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject snak = arr.getJSONObject(i).optJSONObject("mainsnak");
                    if (snak == null) continue;
                    JSONObject v = snak.optJSONObject("datavalue");
                    if (v == null) continue;
                    JSONObject val = v.optJSONObject("value");
                    if (val != null && val.optString("id", "").startsWith("Q")) {
                        ids.add(val.optString("id"));
                    }
                }
            }
            for (int i = 0; i < Math.min(ids.size(), 6); i++) {
                String titulo = tituloParaQid(ids.get(i));
                if (titulo != null) out.add(titulo);
            }
        } catch (Exception e) {
            Log.d("eventos: " + e);
        }
        return out;
    }

    /** Nome do lugar para busca: tira o "Bairro " da frente. */
    static String limparNome(String nome) {
        if (nome == null) return "";
        String n = nome.trim();
        if (n.toLowerCase(java.util.Locale.ROOT).startsWith("bairro ")) n = n.substring(7);
        return n;
    }


    /** ------------------------------------------------------------------ */
    /** Fontes novas: OpenTripMap, GeoNames, Nominatim -------------------- */
    /** ------------------------------------------------------------------ */

    /**
     * OpenTripMap (dados do OpenStreetMap enriquecidos): acha pontos turísticos
     * ao redor, já com verbete em vários idiomas. É a fonte "turística" principal.
     */
    static List<Disp> buscarOpenTripMap(double lat, double lon, int raio, String chave) {
        List<Disp> out = new ArrayList<>();
        if (chave == null || chave.trim().isEmpty()) return out;
        try {
            int metros = Math.min(raio, 20000);
            int km = Math.max(1, Math.round(metros / 1000f));
            String url = "https://api.opentripmap.com/0.1/pt/places/radius?radius=" + metros
                    + "&lon=" + lon + "&lat=" + lat + "&kinds=historic,museums,architecture,religion"
                    + "&rate=2&format=json&limit=50&apikey=" + URLEncoder.encode(chave.trim(), "UTF-8");
            JSONObject o = httpJson(url);
            org.json.JSONArray arr = o.optJSONArray("features");
            if (arr == null) {
                org.json.JSONArray lista = o.optJSONArray("places");
                if (lista != null) lerOpenTrip(lista, out, lat, lon, metros);
                else if (o.has("name")) lerOpenTrip(o, out, lat, lon, metros);
                return out;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject f = arr.getJSONObject(i);
                JSONObject props = f.optJSONObject("properties");
                JSONObject geo = f.optJSONObject("geometry");
                if (props == null || geo == null) continue;
                String nome = props.optString("name", "").trim();
                if (nome.isEmpty()) continue;
                org.json.JSONArray c = geo.optJSONArray("coordinates");
                double lonE = c.getDouble(0), latE = c.getDouble(1);
                out.add(disp("atracao", "otm:" + props.optString("xid", nome), nome, latE, lonE,
                        distancia(lat, lon, latE, lonE), 3.0));
            }
        } catch (Exception e) {
            Log.d("opentripmap: " + e);
        }
        return out;
    }

    private static void lerOpenTrip(org.json.JSONArray lista, List<Disp> out, double lat, double lon, int metros) {
        for (int i = 0; i < lista.length(); i++) {
            JSONObject p = lista.optJSONObject(i);
            if (p == null) continue;
            String nome = p.optString("name", "").trim();
            if (nome.isEmpty()) continue;
            double latP = p.optDouble("point", 0);
            double lonP = p.optDouble("point.lon", 0);
            JSONObject geo = p.optJSONObject("point");
            if (geo != null) {
                latP = geo.optDouble("lat", latP);
                lonP = geo.optDouble("lon", lonP);
            }
            out.add(disp("atracao", "otm:" + p.optString("xid", nome), nome, latP, lonP,
                    distancia(lat, lon, latP, lonP), 3.0));
        }
    }

    private static void lerOpenTrip(JSONObject p, List<Disp> out, double lat, double lon, int metros) {
        String nome = p.optString("name", "").trim();
        if (nome.isEmpty()) return;
        JSONObject geo = p.optJSONObject("point");
        double latP = geo != null ? geo.optDouble("lat", lat) : lat;
        double lonP = geo != null ? geo.optDouble("lon", lon) : lon;
        out.add(disp("atracao", "otm:" + p.optString("xid", nome), nome, latP, lonP,
                distancia(lat, lon, latP, lonP), 3.0));
    }

    /**
     * GeoNames (grátis com usuário registrado): nomes antigos e alternativos dos
     * lugares, população, elevação. Serve para descobrir a antiga denominação.
     */
    static Map<String, String> buscarGeoNames(double lat, double lon, String usuario) {
        Map<String, String> out = new LinkedHashMap<>();
        if (usuario == null || usuario.trim().isEmpty()) return out;
        try {
            String url = "https://secure.geonames.org/findNearbyPlaceNameJSON?lat=" + lat + "&lng=" + lon
                    + "&radius=10&maxRows=5&username=" + URLEncoder.encode(usuario.trim(), "UTF-8");
            JSONObject o = httpJson(url);
            org.json.JSONArray arr = o.optJSONArray("geonames");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject g = arr.getJSONObject(i);
                String nome = g.optString("name", "");
                String alternativos = g.optString("alternateNames", "");
                if (!alternativos.isEmpty()) out.put("Nomes antigos/alternativos", nome + ": " + alternativos);
                if (g.has("population")) out.put("População (GeoNames)", g.optString("population"));
                if (g.has("elevation")) out.put("Altitude (GeoNames)", g.optString("elevation") + " m");
            }
        } catch (Exception e) {
            Log.d("geonames: " + e);
        }
        return out;
    }

    /** Nominatim: identifica o endereço oficial (rua, número, bairro, cidade). */
    static String buscarEnderecoNominatim(double lat, double lon) {
        try {
            String url = "https://nominatim.openstreetmap.org/reverse?format=json&zoom=18&addressdetails=1&lat="
                    + lat + "&lon=" + lon;
            JSONObject o = httpJson(url);
            String disp = o.optString("display_name", "");
            return disp.isEmpty() ? null : disp;
        } catch (Exception e) {
            Log.d("nominatim: " + e);
            return null;
        }
    }


    /** ------------------------------------------------------------------ */
    /** Dicionário de Ruas de São Paulo (API aberta, sem chave) ----------- */
    /** ------------------------------------------------------------------ */

    /** O que o Dicionário de Ruas conta de uma rua de São Paulo. */
    static final class RuaSP {
        String nomeExtenso;
        String nomeAnterior;
        String historico;      // texto limpo
        String legislacao;     // leis e decretos que mudaram o nome
        String fontes;         // jornais e acervos citados
        String fotoAntiga;     // primeira foto histórica
        String fotoAntigaAno;
        String fotoAntigaAcervo;
        java.util.List<String> fotos = new ArrayList<>();
    }

    /**
     * Busca a rua no Dicionário de Ruas de São Paulo. Aceita o nome completo
     * ("Avenida Paulista") ou só o nome. Devolve null quando não é rua de SP.
     */
    static RuaSP dicionarioRuasSP(String nomeCompleto) {
        if (nomeCompleto == null) return null;
        String nome = nomeCompleto.trim();
        if (nome.isEmpty()) return null;
        try {
            String slug = slugRuaSP(nome);
            String url = "https://api.dicionarioderuas.prefeitura.sp.gov.br/api/v1/logradouro"
                    + "?filters[][slug@equal:and]=" + URLEncoder.encode(slug, "UTF-8");
            JSONObject o = httpJson(url);
            org.json.JSONArray arr = o.optJSONArray("data");
            if (arr == null || arr.length() == 0) return null;
            JSONObject d = arr.getJSONObject(0);
            RuaSP r = new RuaSP();
            r.nomeExtenso = d.optString("logradouro_extenso", null);
            r.nomeAnterior = vazio(d.optString("nome_anterior", ""));
            r.historico = htmlParaTexto(d.optString("historico", ""));
            r.fontes = htmlParaTexto(d.optString("fontes", ""));
            StringBuilder leg = new StringBuilder();
            String lei = vazio(d.optString("legislacao_descricao", ""));
            if (lei != null) leg.append(lei);
            String notas = htmlParaTexto(d.optString("notas", ""));
            if (!notas.isEmpty()) {
                if (leg.length() > 0) leg.append(" ");
                leg.append(notas);
            }
            r.legislacao = leg.toString().trim();
            Object fotosObj = d.opt("fotos_logradouro");
            if (fotosObj instanceof JSONObject) {
                JSONObject fo = (JSONObject) fotosObj;
                org.json.JSONArray files = fo.optJSONArray("files");
                if (files != null && files.length() > 0) {
                    String u = files.getJSONObject(0).optString("url", null);
                    if (u != null && u.startsWith("http")) {
                        r.fotoAntiga = u;
                        r.fotoAntigaAno = vazio(fo.optString("ano", ""));
                        r.fotoAntigaAcervo = vazio(fo.optString("acervo", ""));
                        r.fotos.add(u);
                    }
                }
            } else if (fotosObj instanceof org.json.JSONArray) {
                org.json.JSONArray fa = (org.json.JSONArray) fotosObj;
                for (int i = 0; i < fa.length() && i < 6; i++) {
                    JSONObject fo = fa.getJSONObject(i);
                    org.json.JSONArray files = fo.optJSONArray("files");
                    if (files == null || files.length() == 0) continue;
                    String u = files.getJSONObject(0).optString("url", null);
                    if (u != null && u.startsWith("http")) {
                        r.fotos.add(u);
                        if (r.fotoAntiga == null) {
                            r.fotoAntiga = u;
                            r.fotoAntigaAno = vazio(fo.optString("ano", ""));
                            r.fotoAntigaAcervo = vazio(fo.optString("acervo", ""));
                        }
                    }
                }
            }
            return r;
        } catch (Exception e) {
            Log.d("dicionario ruas: " + e);
            return null;
        }
    }

    /** "Avenida Paulista" -> "avenida-paulista" (o formato que a API espera). */
    static String slugRuaSP(String nome) {
        String n = java.text.Normalizer.normalize(nome, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        n = n.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9\\s-]", "").trim();
        n = n.replaceAll("\\s+", "-");
        // a API usa o nome completo com o tipo: "avenida-paulista", "rua-x"
        return n;
    }

    private static String vazio(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }


    /** ------------------------------------------------------------------ */
    /** Internet Archive e Open Library (API aberta, sem chave) ----------- */
    /** ------------------------------------------------------------------ */

    /** Só é usado em textos e links; nunca baixa arquivo do acervo. */

    /** Livros e documentos do Internet Archive que citam o lugar. */
    static List<String> internetArchive(String termo, int limite) {
        List<String> out = new ArrayList<>();
        if (termo == null || termo.trim().isEmpty()) return out;
        try {
            String q = "title:(" + termo.trim() + ") OR description:(" + termo.trim() + ")";
            String url = "https://archive.org/advancedsearch.php?q=" + URLEncoder.encode(q, "UTF-8")
                    + "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year"
                    + "&rows=" + limite + "&output=json";
            JSONObject o = httpJson(url);
            JSONObject resp = o.optJSONObject("response");
            if (resp == null) return out;
            org.json.JSONArray docs = resp.optJSONArray("docs");
            if (docs == null) return out;
            for (int i = 0; i < docs.length(); i++) {
                JSONObject d = docs.getJSONObject(i);
                String titulo = d.optString("title", "");
                if (titulo.isEmpty()) continue;
                String ano = d.optString("year", "");
                String id = d.optString("identifier", "");
                out.add(titulo + (ano.isEmpty() ? "" : " (" + ano + ")")
                        + " — https://archive.org/details/" + id);
            }
        } catch (Exception e) {
            Log.d("internet archive: " + e);
        }
        return out;
    }

    /** Livros publicados sobre o lugar (Open Library). */
    static List<String> openLibrary(String termo, int limite) {
        List<String> out = new ArrayList<>();
        if (termo == null || termo.trim().isEmpty()) return out;
        try {
            String url = "https://openlibrary.org/search.json?q=" + URLEncoder.encode(termo.trim(), "UTF-8")
                    + "&limit=" + limite + "&fields=title,author_name,first_publish_year,key";
            JSONObject o = httpJson(url);
            org.json.JSONArray docs = o.optJSONArray("docs");
            if (docs == null) return out;
            for (int i = 0; i < docs.length(); i++) {
                JSONObject d = docs.getJSONObject(i);
                String titulo = d.optString("title", "");
                if (titulo.isEmpty()) continue;
                StringBuilder sb = new StringBuilder(titulo);
                org.json.JSONArray autores = d.optJSONArray("author_name");
                if (autores != null && autores.length() > 0) {
                    sb.append(" — ").append(autores.optString(0, ""));
                }
                if (d.has("first_publish_year")) {
                    sb.append(" (").append(d.optInt("first_publish_year")).append(")");
                }
                String key = d.optString("key", "");
                if (!key.isEmpty()) sb.append(" — https://openlibrary.org").append(key);
                out.add(sb.toString());
            }
        } catch (Exception e) {
            Log.d("open library: " + e);
        }
        return out;
    }

    /** ------------------------------------------------------------------ */
    /** Vias: achar o artigo certo de uma rua pelo tipo do nome ------------ */

    /** Nomes de vias no raio que o mapa marca com artigo da Wikipédia. */
    static List<Disp> viasComArtigo(double lat, double lon, String nomeAtual) {
        List<Disp> lista = new ArrayList<>();
        try {
            String q = "[out:json][timeout:40];way(around:300," + lat + "," + lon + ")[\"highway\"][\"name\"][\"wikipedia\"];out tags center;";
            JSONObject o = overpass(q);
            org.json.JSONArray els = o.getJSONArray("elements");
            for (int i = 0; i < els.length(); i++) {
                JSONObject e = els.getJSONObject(i);
                JSONObject t = e.optJSONObject("tags");
                if (t == null) continue;
                String nome = t.optString("name", "");
                String wp = t.optString("wikipedia", "");
                String wd = t.optString("wikidata", "");
                double[] pos = elementoPos(e, t);
                if (pos == null) continue;
                java.util.regex.Matcher m = PatternWIKI.matcher(wp);
                if (!m.find()) continue;
                String titulo = m.group(1).trim();
                double d = distancia(lat, lon, pos[0], pos[1]);
                Disp x = disp("wiki", "viawik:" + nome, titulo, pos[0], pos[1], d, 3.0);
                x.extra = wd;
                x.extraNome = nome;
                lista.add(x);
            }
        } catch (Exception e) {
            Log.d("vias wikip" + ": " + e);
        }
        if (nomeAtual != null) {
            lista.sort((a, b) -> {
                boolean aPref = a.extraNome != null && a.extraNome.equalsIgnoreCase(nomeAtual) ? true : false;
                boolean bPref = b.extraNome != null && b.extraNome.equalsIgnoreCase(nomeAtual) ? true : false;
                if (aPref != bPref) return aPref ? -1 : 1;
                return Double.compare(a.distancia, b.distancia);
            });
        }
        return lista;
    }

    private static final java.util.regex.Pattern PatternWIKI =
            java.util.regex.Pattern.compile("pt[: ]([^;]+)", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Texto do artigo de uma via (título vindo do mapa). */
    static Artigo artigoDaVia(Disp d) {
        if (d == null) return null;
        Artigo a = artigo(d.name);
        if (a.titulo == null || a.resumo == null || a.resumo.isEmpty()) return null;
        a.tituloReal = d.name;
        return a;
    }

    /** Wikipédia quando o lugar só tem nome e categoria (ruas, praças). */
    static Disp wikipediaPorTitulo(String nome, double lat, double lon, String kind) {
        if (nome == null) return null;
        try {
            String candidato = nome.trim();
            if (kind != null && kind.equals("via") && !candidato.matches("(?i).*\b(rua|avenida|alameda|largo|viaduto|travessa|praça|praca|estrada|parque|beco|via)\b.*")) {
                candidato = "Rua " + candidato;
            }
            String url = "https://pt.wikipedia.org/w/api.php?action=query&list=geosearch"
                    + "&gscoord=" + lat + "%7C" + lon + "&gsradius=3000&gslimit=50&gsnamespace=0"
                    + "&format=json&formatversion=2";
            JSONObject o = httpJson(url);
            org.json.JSONArray arr = o.getJSONObject("query").getJSONArray("geosearch");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.getJSONObject(i);
                String t = x.optString("title", "");
                if (t.equalsIgnoreCase(candidato) || t.equalsIgnoreCase(nome)
                        || t.toLowerCase(java.util.Locale.ROOT).contains(nome.toLowerCase(java.util.Locale.ROOT))) {
                    Disp d = disp("wiki", "wikiachei:" + t, t, x.getDouble("lat"), x.getDouble("lon"),
                            x.optDouble("dist", 9999), 3.0);
                    d.nomePorQid = qidPorTitulo(t);
                    return d;
                }
            }
        } catch (Exception e) {
            Log.d("wiki por titulo" + ": " + e);
        }
        return null;
    }

    /** Ruas que cruzam (ou estão perto de) uma via. */
    static List<String> cruzaRuas(double lat, double lon, int raio) {
        List<String> out = new ArrayList<>();
        try {
            String q = "[out:json][timeout:40];way(around:" + raio + "," + lat + "," + lon + ")[\"highway\"][\"name\"];out tags;";
            JSONObject o = overpass(q);
            org.json.JSONArray els = o.getJSONArray("elements");
            java.util.Map<String, Integer> c = new java.util.LinkedHashMap<>();
            for (int i = 0; i < els.length(); i++) {
                JSONObject e = els.getJSONObject(i);
                JSONObject t = e.optJSONObject("tags");
                if (t == null) continue;
                String nome = t.optString("name", "").trim();
                if (nome.isEmpty()) continue;
                Integer n = c.get(nome);
                c.put(nome, n == null ? 1 : n + 1);
            }
            List<java.util.Map.Entry<String, Integer>> l = new ArrayList<>(c.entrySet());
            l.sort((a, b) -> b.getValue() - a.getValue());
            for (int i = 0; i < Math.min(6, l.size()); i++) out.add(l.get(i).getKey());
        } catch (Exception e) {
            Log.d("cruza ruas" + ": " + e);
        }
        return out;
    }

    /** ------------------------------------------------------------------ */
    /** HTTP --------------------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    private static final String[] OVERPASS = {
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://overpass.private.coffee/api/interpreter"
    };

    private static JSONObject overpass(String consulta) throws Exception {
        Exception ultimo = null;
        for (String ep : OVERPASS) {
            for (int tentativa = 0; tentativa < 2; tentativa++) {
                try {
                    String corpo = httpTextoPost(ep, "data=" + URLEncoder.encode(consulta, "UTF-8"));
                    if (corpo != null && corpo.trim().startsWith("{")) return new JSONObject(corpo);
                    ultimo = new Exception("resposta inválida do Overpass");
                } catch (Exception e) {
                    ultimo = e;
                }
                try {
                    Thread.sleep(2500);
                } catch (InterruptedException ignored) {
                }
            }
        }
        if (ultimo != null) throw ultimo;
        return new JSONObject();
    }

    private static JSONObject httpJson(String url) throws Exception {
        return new JSONObject(httpTexto(url));
    }

    private static HttpURLConnection abrir(String url, String metodo) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(metodo);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "*/*");
        c.setConnectTimeout(20000);
        c.setReadTimeout(90000);
        return c;
    }

    static String httpTexto(String url) throws Exception {
        HttpURLConnection c = abrir(url, "GET");
        try {
            return lerResposta(c);
        } finally {
            c.disconnect();
        }
    }

    private static String httpTextoPost(String url, String corpo) throws Exception {
        HttpURLConnection c = abrir(url, "POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        try {
            try (OutputStream os = c.getOutputStream()) {
                os.write(corpo.getBytes(StandardCharsets.UTF_8));
            }
            return lerResposta(c);
        } finally {
            c.disconnect();
        }
    }

    private static String httpTextoPostComJson(String url, String corpoJson, String apiKey) throws Exception {
        HttpURLConnection c = abrir(url, "POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        if (apiKey != null && !apiKey.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + apiKey);
        }
        try {
            try (OutputStream os = c.getOutputStream()) {
                os.write(corpoJson.getBytes(StandardCharsets.UTF_8));
            }
            return lerResposta(c);
        } finally {
            c.disconnect();
        }
    }

    private static String lerResposta(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) throw new Exception("HTTP " + code);
        String enc = c.getContentEncoding();
        if ("gzip".equalsIgnoreCase(enc)) in = new GZIPInputStream(in);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        String txt = bos.toString("UTF-8");
        if (code >= 400) throw new Exception("HTTP " + code + ": " + txt.substring(0, Math.min(200, txt.length())));
        return txt;
    }

    static String urlEncode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
