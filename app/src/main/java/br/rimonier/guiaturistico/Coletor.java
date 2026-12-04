package br.rimonier.guiaturistico;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/**
 * Coleta o "pacote do lugar": Wikipédia, Wikidata, OSM, Commons, IBGE e a
 * curiosidade local. Esse pacote fica salvo no banco para aparecer na hora.
 *
 * O foco é FATO CONCRETO: ano, data, nome, número. "Farofa" genérica
 * ("eventos culturais", "vida boêmia") não entra na aula do ponto.
 * Bairros e cidades continuam com panorama geral, de propósito.
 */
final class Coletor {

    private Coletor() {}

    static String tipoAmigavel(String kind, String tagTipo) {
        if (tagTipo != null && !tagTipo.isEmpty()) {
            switch (tagTipo) {
                case "restaurant": return "Restaurante histórico";
                case "theatre": return "Teatro";
                case "museum": return "Museu ou centro cultural";
                default: break;
            }
        }
        if (kind == null) return "Ponto de interesse";
        switch (kind) {
            case "via": return "Rua / avenida";
            case "bairro": return "Bairro";
            case "praca": return "Praça";
            case "atracao": return "Ponto turístico";
            case "historico": return "Ponto histórico";
            case "patrimonio": return "Patrimônio";
            case "parque": return "Parque";
            case "museu": return "Museu";
            case "teatro": return "Teatro";
            case "estacao": return "Estação de trem / metrô";
            case "quartel": return "Quartel";
            case "faculdade": return "Universidade / faculdade";
            case "mirante": return "Mirante / vista panorâmica";
            case "galeria": return "Galeria / centro cultural";
            case "shopping": return "Shopping";
            case "facilidade": return "Facilidade";
            case "cidade": return "Cidade";
            case "wiki": return "Ponto de interesse";
            default: return "Ponto de interesse";
        }
    }

    static boolean temSubstancia(Banco.Lugar l) {
        // Facilidade (restaurante, posto, farmácia, mercado) não vira "aula":
        // só aparece no mapa e na tela quando o usuário toca nela.
        if (l.kind != null && l.kind.equals("facilidade")) return false;
        return (l.resumo != null && l.resumo.length() > 60)
                || (l.fatos != null && !l.fatos.isEmpty())
                || (l.historia != null && l.historia.length() > 200);
    }

    private static boolean precisaColetar(Banco.Lugar l) {
        if (l == null) return true;
        if (l.resumo == null || l.resumo.isEmpty()) return true;
        if (l.fatos == null || l.fatos.isEmpty()) return true;
        if ((l.historia == null || l.historia.isEmpty()) && !temSubstancia(l)) return true;
        return false;
    }

    /**
     * Completa a linha do banco. Só baixa o que ainda falta — em rota e sem
     * bateria sobrando, nada é refeito.
     */
    static void coletar(Context ctx, Banco.Lugar l) {
        if (l == null) return;
        Banco bd = Banco.de(ctx);
        Prefs prefs = Prefs.de(ctx);
        boolean wikiOn = prefs.fonteLigada("Wikipédia");
        boolean wdOn = prefs.fonteLigada("Wikidata");
        boolean commonsOn = prefs.fonteLigada("Wikimedia Commons");

        // 1) Wikidata: foto, Commons, data de fundação, patrimônio
        if (wdOn && (l.wikidata == null || l.wikidata.isEmpty())) {
            String qid = Fontes.qidPorTitulo(tituloParaBusca(l));
            if (qid != null) {
                bd.atualizarCampo(l.chave, "wikidata", qid);
                l.wikidata = qid;
            }
        }
        Fontes.Wikic wi = null;
        if (l.wikidata != null && l.wikidata.startsWith("Q")) {
            Set<String> ids = new HashSet<>();
            ids.add(l.wikidata);
            Map<String, Fontes.Wikic> w = Fontes.wikidataPorIds(ids);
            wi = w.get(l.wikidata);
            if (wi != null) {
                if (commonsOn && (l.commons == null || l.commons.isEmpty())) {
                    String c = wi.categoriaCommons;
                    if (c == null && wi.tituloPt != null) c = wi.tituloPt;
                    if (c != null) {
                        bd.atualizarCampo(l.chave, "commons", c);
                        l.commons = c;
                    }
                }
                if (wi.tituloPt != null && !wi.tituloPt.isEmpty()
                        && ("bairro".equals(l.kind) || "via".equals(l.kind) || "cidade".equals(l.kind))) {
                    l.titulo = manterTipoTitulo(l.kind, wi.tituloPt);
                    bd.atualizarCampo(l.chave, "titulo", l.titulo);
                }
            }
        }

        // 2) Foto principal
        if (commonsOn && (l.foto == null || l.foto.isEmpty())) {
            String foto = Fontes.fotoCommons(l.wikidata);
            if (foto != null) {
                bd.atualizarCampo(l.chave, "foto", foto);
                l.foto = foto;
            }
        }

        // 3) Conteúdo da Wikipédia (resumo + história)
        boolean precisa = precisaColetar(l) && wikiOn;
        if (precisa) {
            String titulo = tituloParaBusca(l);
            Fontes.Artigo art = Fontes.artigo(titulo);
            if (art.titulo == null || art.resumo == null || art.resumo.isEmpty()) {
                Fontes.Disp d = Fontes.wikipediaPorTitulo(l.titulo, l.lat, l.lon, l.kind);
                if (d != null) {
                    art = Fontes.artigo(d.name);
                    titulo = d.name;
                }
            }
            // Página de desambiguação não serve: tenta a versão ligada ao bairro/cidade
            if (art.resumo != null && Fontes.ehDesambiguacao(art.titulo, art.resumo,
                    wi == null ? null : wi.descricaoPt)) {
                String regiao = null;
                try {
                    java.util.Map<String, Fontes.Disp> regiaoCtx = Fontes.buscarLugarConteiner(l.lat, l.lon);
                    if (regiaoCtx.get("bairro") != null) regiao = regiaoCtx.get("bairro").name;
                    else if (regiaoCtx.get("cidade") != null) regiao = regiaoCtx.get("cidade").name;
                } catch (Exception ignored) {
                }
                String alt = Fontes.tituloAlternativo(titulo, regiao, l.lat, l.lon);
                if (alt != null) {
                    Fontes.Artigo altArt = Fontes.artigo(alt);
                    if (altArt.resumo != null && !Fontes.ehDesambiguacao(altArt.titulo, altArt.resumo, null)) {
                        art = altArt;
                        titulo = alt;
                        bd.atualizarCampo(l.chave, "titulo_fonte", alt);
                        if (altArt.titulo != null && !altArt.titulo.isEmpty()
                                && ("atracao".equals(l.kind) || "wiki".equals(l.kind))) {
                            l.titulo = Fontes.limparNome(alt);
                            bd.atualizarCampo(l.chave, "titulo", l.titulo);
                        }
                    }
                }
            }
            if (art.resumo != null && art.resumo.length() > 2) {
                String resumo = art.resumo;
                if (wi != null && wi.descricaoPt != null && !wi.descricaoPt.isEmpty()) {
                    String primeira = resumo.split("\\. ")[0];
                    if (!resumo.toLowerCase(Locale.ROOT).startsWith(wi.descricaoPt.toLowerCase(Locale.ROOT))) {
                        resumo = "É " + wi.descricaoPt + ". " + resumo;
                    }
                }
                bd.atualizarCampo(l.chave, "resumo", resumo);
                l.resumo = resumo;
            }
            if (art.texto != null && art.texto.length() > 20) {
                String hist = Fontes.recortar(art.texto, 7000);
                bd.atualizarCampo(l.chave, "historia", hist);
                l.historia = hist;
            }
            if ((l.foto == null || l.foto.isEmpty()) && art.imagem != null) {
                bd.atualizarCampo(l.chave, "foto", art.imagem);
                l.foto = art.imagem;
            }
            bd.atualizarCampo(l.chave, "titulo_fonte", titulo);
        }

        // 4) Datas de fundação e patrimônio como fato
        List<String> linhas = linhasDeFontes(l.fontes);

        // 5) Fotos antigas/específicas do Commons
        if (commonsOn && (l.fotos == null || l.fotos.isEmpty())) {
            String cat = l.commons != null && !l.commons.isEmpty() ? l.commons : l.titulo;
            List<String> fs = Fontes.fotosCommons(cat, 8);
            if (!fs.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (String f : fs) {
                    if (f.equals(l.foto)) continue;
                    if (sb.length() > 0) sb.append("|");
                    sb.append(f);
                    if (sb.toString().split("\\|").length >= 5) break;
                }
                if (sb.length() > 0) {
                    bd.atualizarCampo(l.chave, "fotos", sb.toString());
                    l.fotos = sb.toString();
                }
            }
        }

        String histRua = l.historicoRuaSP;
        // 5b) Dicionário de Ruas de São Paulo: história oficial, nome antigo e
        // foto antiga datada. Vale só para ruas (e só se a fonte estiver ligada).
        if (prefs.fonteLigada("Dicionário de Ruas") && "via".equals(l.kind)
                && (l.endereco == null || !l.endereco.contains("dicionarioderuas"))) {
            Fontes.RuaSP rua = Fontes.dicionarioRuasSP(l.titulo);
            if (rua != null) {
                StringBuilder sb = new StringBuilder();
                if (rua.nomeAnterior != null) {
                    sb.append("Antes se chamava ").append(rua.nomeAnterior).append(". ");
                }
                if (rua.legislacao != null && !rua.legislacao.isEmpty()) {
                    sb.append(rua.legislacao).append(" ");
                }
                if (rua.historico != null && !rua.historico.isEmpty()) {
                    String hist = Fontes.recortar(rua.historico, 2500);
                    sb.append(hist);
                }
                if (sb.length() > 0) {
                    bd.atualizarCampo(l.chave, "historico_ruasp", sb.toString().trim());
                }
                if (rua.fotoAntiga != null && (l.foto == null || l.foto.isEmpty())) {
                    bd.atualizarCampo(l.chave, "foto", rua.fotoAntiga);
                }
                if (rua.fotoAntiga != null) {
                    bd.atualizarCampo(l.chave, "foto_antiga", rua.fotoAntiga);
                }
                bd.atualizarCampo(l.chave, "endereco", "dicionarioderuas:"
                        + (rua.nomeExtenso == null ? l.titulo : rua.nomeExtenso));
            }
        }

        // 6) FATOS: aniversário do lugar + eventos que aconteceram aqui
        if (l.fatos == null || l.fatos.isEmpty()) {
            String fatos = montarFatos(l, wi);
            if (fatos != null && !fatos.isEmpty()) {
                bd.atualizarCampo(l.chave, "fatos", fatos);
                l.fatos = fatos;
            }
        }

        // 7) Curiosidade prática (cruzamento de ruas) — bairro não precisa
        if ((l.curiosidade == null || l.curiosidade.isEmpty()) && !"bairro".equals(l.kind)
                && !"cidade".equals(l.kind)) {
            String cur = curiosidade(l);
            if (cur != null) {
                bd.atualizarCampo(l.chave, "curiosidade", cur);
                l.curiosidade = cur;
            }
        }

        // 7b) Livros e documentos que falam deste lugar (acervos abertos)
        if ((l.livros == null || l.livros.isEmpty())
                && (prefs.fonteLigada("Internet Archive") || prefs.fonteLigada("Open Library"))) {
            List<String> linhasLivros = new ArrayList<>();
            String busca = Fontes.limparNome(l.titulo);
            if (prefs.fonteLigada("Internet Archive")) {
                for (String s2 : Fontes.internetArchive(busca, 4)) {
                    linhasLivros.add("Internet Archive: " + s2);
                }
            }
            if (prefs.fonteLigada("Open Library")) {
                for (String s2 : Fontes.openLibrary(busca, 4)) {
                    linhasLivros.add("Open Library: " + s2);
                }
            }
            if (!linhasLivros.isEmpty()) {
                bd.atualizarCampo(l.chave, "livros", String.join("\n", linhasLivros));
                l.livros = String.join("\n", linhasLivros);
            }
        }

        // 8) IBGE, para cidades
        if ("cidade".equals(l.kind) && prefs.fonteLigada("IBGE") && (l.ibge == null || l.ibge.isEmpty())) {
            String ib = Fontes.ibgeMunicipio(l.titulo, null);
            if (ib != null) {
                bd.atualizarCampo(l.chave, "ibge", ib);
                l.ibge = ib;
            }
        }

        // 9) Fontes guardadas para a tela
        StringBuilder fontes = new StringBuilder();
        String tt = tituloParaBusca(l);
        if (wikiOn && tt != null && !tt.isEmpty()) {
            fontes.append("Wikipédia: https://pt.wikipedia.org/wiki/")
                    .append(Fontes.urlEncode(tt.replace(' ', '_'))).append("|");
        }
        if (wdOn && l.wikidata != null && l.wikidata.startsWith("Q")) {
            fontes.append("Wikidata: https://www.wikidata.org/wiki/").append(l.wikidata).append("|");
        }
        if (prefs.fonteLigada("OpenStreetMap")) fontes.append("OpenStreetMap: https://www.openstreetmap.org/?mlat=").append(l.lat)
                .append("&mlon=").append(l.lon).append("#map=16/").append(l.lat).append("/").append(l.lon)
                .append("|");
        if (commonsOn && l.commons != null && !l.commons.isEmpty()) {
            fontes.append("Wikimedia Commons: https://commons.wikimedia.org/wiki/Category:")
                    .append(Fontes.urlEncode(l.commons.replace("Category:", "").replace(' ', '_')))
                    .append("|");
        }
        bd.atualizarCampo(l.chave, "fontes", fontes.toString());
    }

    /** ------------------------------------------------------------------ */
    /** Fatos concretos ---------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    /**
     * Junta: (a) o fato de fundação/inauguração com a data exata do Wikidata,
     * (b) as frases datadas da própria Wikipédia e (c) os eventos associados
     * ao lugar (Semana de Arte Moderna, atentado da rua Tonelero etc.).
     */
    static String montarFatos(Banco.Lugar l, Fontes.Wikic wi) {
        List<String> fora = new ArrayList<>();

        if (wi != null && wi.dataFundacao > 0 && !"bairro".equals(l.kind) && !"cidade".equals(l.kind)) {
            boolean via = "via".equals(l.kind);
            String quando = dataLegivel(wi.dataFundacao);
            Fontes.Fato f = new Fontes.Fato();
            f.forca = 5;
            f.fonte = "Wikidata";
            f.frase = (via ? "Inaugurada em " + quando + "." : "Fundado em " + quando + ".")
                    + (wi.descricaoPt != null ? " É " + wi.descricaoPt + "." : "");
            fora.add(f.linha());
        }

        // Fatos da história oficial da rua (Dicionário de Ruas da Prefeitura)
        if (l.historicoRuaSP != null && !l.historicoRuaSP.isEmpty()) {
            List<Fontes.Fato> fsRua = Fontes.extrairFatos(l.historicoRuaSP, "Dicionário de Ruas (SP)", 10);
            for (Fontes.Fato f : fsRua) fora.add(f.linha());
        }
        if (l.historia != null && !l.historia.isEmpty()) {
            List<Fontes.Fato> fs = Fontes.extrairFatos(l.historia, "Wikipédia", 14);
            for (Fontes.Fato f : fs) {
                if (wi != null && wi.dataFundacao > 0 && f.frase.contains(String.valueOf(wi.dataFundacao))) {
                    continue;
                }
                f.fonte = "Wikipédia";
                fora.add(f.linha());
            }
        }

        // Eventos ligados ao lugar (Wikidata P793/P921: evento historicamente associado)
        if (wi != null && wi.ligadoA != null) {
            for (String ev : Fontes.eventosLigados(wi.qid)) {
                String frase = Fontes.fraseDoEvento(ev);
                if (frase == null) continue;
                Fontes.Fato f = new Fontes.Fato();
                f.forca = 6;
                f.fonte = "Wikidata";
                f.frase = frase + " — " + ev + ".";
                fora.add(f.linha());
            }
        }
        return String.join("\n", fora);
    }

    static String dataLegivel(long aaaammdd) {
        if (aaaammdd <= 10000000L) return String.valueOf(aaaammdd);
        long ano = aaaammdd / 10000;
        long mes = (aaaammdd / 100) % 100;
        long dia = aaaammdd % 100;
        String[] meses = {"", "janeiro", "fevereiro", "março", "abril", "maio", "junho",
                "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};
        if (mes >= 1 && mes <= 12) return dia + " de " + meses[(int) mes] + " de " + ano;
        return String.valueOf(ano);
    }

    /** Fato curto para a notificação: o mais "jornalístico" que tiver. */
    static String fatoDestaque(Banco.Lugar l) {
        if (l == null) return null;
        if (l.fatos != null && !l.fatos.isEmpty()) {
            for (String f : l.fatos.split("\n")) {
                Fontes.Fato fa = Fontes.Fato.deLinha(f);
                if (fa != null && fa.frase.length() > 30) return fa.frase;
            }
        }
        return null;
    }

    static String curiosidade(Banco.Lugar l) {
        StringBuilder sb = new StringBuilder();
        if ("via".equals(l.kind)) {
            List<String> vias = Fontes.cruzaRuas(l.lat, l.lon, 220);
            StringBuilder ruas = new StringBuilder();
            for (String s : vias) {
                if (ruas.length() > 0) ruas.append(", ");
                ruas.append(s);
            }
            if (ruas.length() > 0) sb.append("Cruza ou é cruzada por ").append(ruas).append(". ");
        }
        if (l.fotos != null && !l.fotos.isEmpty()) {
            int n = l.fotos.split("\\|").length + (l.foto != null ? 1 : 0);
            sb.append(n).append(" fotografias no Wikimedia Commons. ");
        }
        return sb.toString().trim().isEmpty() ? null : sb.toString().trim();
    }

    /** Título que vale a pena buscar na Wikipédia. */
    static String tituloParaBusca(Banco.Lugar l) {
        if (l.tituloFonte != null && !l.tituloFonte.isEmpty()) return l.tituloFonte;
        if ("bairro".equals(l.kind) && l.titulo.toLowerCase(Locale.ROOT).startsWith("bairro ")) {
            return l.titulo.substring(7);
        }
        return l.titulo;
    }

    static String manterTipoTitulo(String kind, String titulo) {
        if (titulo == null || titulo.trim().isEmpty()) return titulo;
        if ("bairro".equals(kind) && !titulo.toLowerCase(Locale.ROOT).startsWith("bairro")) {
            return "Bairro " + titulo;
        }
        return titulo;
    }

    private static List<String> linhasDeFontes(String fontes) {
        List<String> out = new ArrayList<>();
        if (fontes == null) return out;
        for (String s : fontes.split("\\|")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    static List<String> linhasFontes(String fontes) {
        return linhasDeFontes(fontes);
    }

    static String recortar(String texto, int limite) {
        return Fontes.recortar(texto, limite);
    }

    static String primeiraFrase(String texto, int limite) {
        if (texto == null) return "";
        String t = texto.trim();
        if (t.length() <= limite) return t;
        int corte = t.indexOf("\n");
        if (corte > 20 && corte < limite) return t.substring(0, corte).trim();
        corte = t.indexOf(". ", (int) (limite * 0.5));
        if (corte < 0 || corte > limite) corte = limite;
        return t.substring(0, Math.min(corte + 1, t.length())).trim();
    }

    static String juntar(JSONArray arr) {
        if (arr == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            String t = arr.optString(i, "");
            if (!t.trim().isEmpty()) {
                if (sb.length() > 0) sb.append("\n\n");
                sb.append(t.trim());
            }
        }
        return sb.toString();
    }

    static Map<String, String> mapa() {
        return new LinkedHashMap<>();
    }

    static JSONObject json(String chave, String valor) {
        JSONObject o = new JSONObject();
        try {
            o.put(chave, valor);
        } catch (Exception ignored) {
        }
        return o;
    }
}
