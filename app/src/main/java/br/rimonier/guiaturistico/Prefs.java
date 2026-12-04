package br.rimonier.guiaturistico;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Ajustes do app. A chave de IA fica guardada num armazenamento local criptografado,
 * nunca no código nem no GitHub.
 */
public final class Prefs {

    private static final String ARQ = "guia_prefs";

    // Modos de processamento do texto
    public static final int MODO_CONVENCIONAL = 0; // só Wikipédia (grátis)
    public static final int MODO_INTELIGENTE = 1;  // DeepSeek Flash organiza a aula (baixo custo)
    public static final int MODO_PROFUNDA = 2;     // IA pesquisa e cruza várias fontes (variável)

    private final SharedPreferences sp;
    private static Context appCtx;

    /** Versão instalada (ex.: "v2"), lida do aplicativo na primeira chamada. */
    public static void guardarVersao(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            c.getSharedPreferences(ARQ, Context.MODE_PRIVATE).edit().putString("versao_app", v).apply();
        } catch (Exception ignored) {
        }
    }

    public static String versao(Context c) {
        String v = c.getApplicationContext().getSharedPreferences(ARQ, Context.MODE_PRIVATE)
                .getString("versao_app", null);
        if (v == null) {
            guardarVersao(c);
            v = c.getApplicationContext().getSharedPreferences(ARQ, Context.MODE_PRIVATE)
                    .getString("versao_app", "?");
        }
        return "v" + v;
    }

    private Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(ARQ, Context.MODE_PRIVATE);
    }

    public static Prefs de(Context c) {
        appCtx = c.getApplicationContext();
        return new Prefs(c);
    }

    public static Context app() {
        return appCtx;
    }

    // ---- Modo de texto ----
    public int modo() {
        return sp.getInt("modo", MODO_CONVENCIONAL);
    }

    public void setModo(int m) {
        sp.edit().putInt("modo", m).apply();
    }

    public static String nomeModo(int m) {
        switch (m) {
            case MODO_INTELIGENTE: return "Inteligente";
            case MODO_PROFUNDA: return "Profunda";
            default: return "Convencional";
        }
    }

    public static String descricaoModo(int m) {
        switch (m) {
            case MODO_INTELIGENTE:
                return "DeepSeek Flash organiza a informação como uma aula de história. Custo baixo.";
            case MODO_PROFUNDA:
                return "A IA pesquisa e contextualiza várias fontes (história, política, economia, arquitetura e cultura). Custo variável.";
            default:
                return "Mostra a informação direto da Wikipédia. Funciona sem custo e sem IA.";
        }
    }

    // ---- IA ----
    public String chaveIA() {
        String v = sp.getString("chave_ia", null);
        if (v == null) return "";
        try {
            return Cripto.abrir(v);
        } catch (Exception e) {
            return "";
        }
    }

    public void setChaveIA(String chave) {
        String base = chave == null ? "" : chave.trim();
        sp.edit().putString("chave_ia", base.isEmpty() ? null : Cripto.selar(base)).apply();
    }

    public boolean temChaveIA() {
        return !chaveIA().isEmpty();
    }

    public String modeloIA() {
        return sp.getString("modelo_ia", "deepseek-chat");
    }

    public void setModeloIA(String modelo) {
        sp.edit().putString("modelo_ia", modelo == null || modelo.trim().isEmpty()
                ? "deepseek-chat" : modelo.trim()).apply();
    }

    public String enderecoIA() {
        return sp.getString("endereco_ia", "https://api.deepseek.com").trim();
    }

    public void setEnderecoIA(String endereco) {
        String e = endereco == null || endereco.trim().isEmpty()
                ? "https://api.deepseek.com" : endereco.trim();
        sp.edit().putString("endereco_ia", e).apply();
    }

    // ---- Localização ----
    public boolean acompanharEmSegundoPlano() {
        return sp.getBoolean("segundo_plano", true);
    }

    public void setSegundoPlano(boolean b) {
        sp.edit().putBoolean("segundo_plano", b).apply();
    }

    public boolean avisoDeTela() {
        return sp.getBoolean("aviso_tela", true);
    }

    public void setAvisoDeTela(boolean b) {
        sp.edit().putBoolean("aviso_tela", b).apply();
    }

    public boolean avisarFavoritos() {
        return sp.getBoolean("avisar_favoritos", true);
    }

    public void setAvisarFavoritos(boolean b) {
        sp.edit().putBoolean("avisar_favoritos", b).apply();
    }

    /** Quando este lugar avisou por último (para não repetir enquanto a pessoa está nele). */
    public long ultimoAvisoDe(String chave) {
        return sp.getLong("aviso_em:" + chave, 0);
    }

    public void marcarAvisoDe(String chave) {
        sp.edit().putLong("aviso_em:" + chave, System.currentTimeMillis()).apply();
    }

    /** Se o lugar já avisou há menos de X e a pessoa continua por perto, não repete. */
    public boolean avisadoRecentemente(String chave, long limiteMs) {
        long t = ultimoAvisoDe(chave);
        return t > 0 && System.currentTimeMillis() - t < limiteMs;
    }

    public boolean visitado(String chave) {
        return sp.getBoolean("visitado:" + chave, false);
    }

    public void marcarVisitado(String chave) {
        sp.edit().putBoolean("visitado:" + chave, true).apply();
    }

    public void limparVisitados() {
        SharedPreferences.Editor ed = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith("visitado:")) ed.remove(k);
        }
        ed.apply();
    }

    /**
     * Botão "Facilidades": restaurante, posto de combustível, farmácia e mercado.
     * Desligado por padrão — o foco é o guia histórico.
     */
    public boolean facilidades() {
        return sp.getBoolean("facilidades", false);
    }

    public void setFacilidades(boolean ligado) {
        sp.edit().putBoolean("facilidades", ligado).apply();
    }

    // ---- Fontes escolhidas (check list) ----
    /** Lista fixa com o nome de cada fonte. */
    public static final String[] FONTES = {
            "Wikipédia", "Wikidata", "OpenStreetMap", "Wikimedia Commons", "OpenTripMap",
            "GeoNames", "Nominatim", "Dicionário de Ruas", "Internet Archive",
            "Open Library", "IBGE", "IA (DeepSeek)"
    };

    public boolean fonteLigada(String nome) {
        return sp.getBoolean("fonte:" + nome, true);
    }

    public void setFonteLigada(String nome, boolean ligada) {
        sp.edit().putBoolean("fonte:" + nome, ligada).apply();
    }

    public boolean semFonteNenhuma() {
        for (String f : FONTES) if (!"IA (DeepSeek)".equals(f) && fonteLigada(f)) return false;
        return true;
    }

    // ---- Chaves das fontes abertas (grátis, mas com cadastro) ----
    public String chaveOpenTripMap() {
        return sp.getString("chave_otm", "").trim();
    }

    public void setChaveOpenTripMap(String v) {
        sp.edit().putString("chave_otm", v == null ? "" : v.trim()).apply();
    }

    public String usuarioGeoNames() {
        return sp.getString("geonames_user", "").trim();
    }

    public void setUsuarioGeoNames(String v) {
        sp.edit().putString("geonames_user", v == null ? "" : v.trim()).apply();
    }

    /** Se o raio é grande, o app mostra muitos pontos no mapa. */
    public boolean mostrarGrande() {
        return sp.getBoolean("mostrar_grande", false);
    }

    public void setMostrarGrande(boolean b) {
        sp.edit().putBoolean("mostrar_grande", b).apply();
    }

    // ---- Chave liga/desliga do acompanhamento ----
    /** Se o guia está ligado (GPS e preparação). */
    public boolean guiaLigado() {
        return sp.getBoolean("guia_ligado", true);
    }

    public void setGuiaLigado(boolean ligado) {
        sp.edit().putBoolean("guia_ligado", ligado).apply();
    }

    // ---- Raio e tolerância ----
    /** Opções de raio, de 100 m a 50 km. */
    public static final int[] RAIOS = {
            100, 200, 500, 1000, 2000, 3000, 5000, 10000, 20000, 30000, 50000, 100000
    };

    /** Raio principal (m). Dentro dele, o app avisa o lugar. Padrão: 1 km. */
    public int raio() {
        return sp.getInt("raio", 1000);
    }

    public void setRaio(int r) {
        sp.edit().putInt("raio", Math.max(100, Math.min(100000, r))).apply();
    }

    /** Texto do raio: metro até 1 km, depois em quilômetros. */
    public static String textoRaio(int r) {
        if (r < 1000) return r + " m";
        if (r % 1000 == 0) return (r / 1000) + " km";
        return String.format(java.util.Locale.US, "%.1f km", r / 1000.0);
    }

    /** Tolerância (m): bairros e pontos importantes aparecem mais longe. */
    public int tolerancia() {
        return sp.getInt("tolerancia", 3000);
    }

    public void setTolerancia(int t) {
        sp.edit().putInt("tolerancia", Math.max(500, Math.min(10000, t))).apply();
    }

    // ---- Varredura de fundo ----
    public long ultimaVarredura() {
        return sp.getLong("ultima_varredura", 0);
    }

    public void setUltimaVarredura(long t) {
        sp.edit().putLong("ultima_varredura", t).apply();
    }

    public long ultimaCoordenada() {
        return sp.getLong("ultima_coordenada", 0);
    }

    public void setUltimaCoordenada(long t) {
        sp.edit().putLong("ultima_coordenada", t).apply();
    }

    public long ultimoAviso() {
        return sp.getLong("ultimo_aviso", 0);
    }

    public void setUltimoAviso(long t) {
        sp.edit().putLong("ultimo_aviso", t).apply();
    }

    public String chaveLugarAberto() {
        return sp.getString("lugar_aberto", null);
    }

    public void setLugarAberto(String chave) {
        sp.edit().putString("lugar_aberto", chave).apply();
    }

    public String chavePendente() {
        return sp.getString("pendente", null);
    }

    public void setPendente(String chave) {
        sp.edit().putString("pendente", chave).apply();
    }

    // ---- Região onde o usuário está (para a varredura não gastar bateria) ----
    public String regiaoAtual() {
        return sp.getString("regiao_atual", null);
    }

    public void setRegiaoAtual(String chave) {
        sp.edit().putString("regiao_atual", chave).apply();
    }

    public long ultimaVarreduraLocal() {
        return sp.getLong("varredura_local", 0);
    }

    public void setUltimaVarreduraLocal(long t) {
        sp.edit().putLong("varredura_local", t).apply();
    }
}
