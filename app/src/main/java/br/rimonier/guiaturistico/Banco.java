package br.rimonier.guiaturistico;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.location.Location;

/**
 * Banco local do guia. Guarda tudo o que já foi descoberto (Wikipédia, OSM,
 * Commons, IBGE e o texto da IA) para que, ao abrir o celular, a história do
 * lugar apareça na hora, sem precisar pesquisar de novo.
 */
final class Banco extends SQLiteOpenHelper {

    private static final String ARQ = "guia.db";
    private static final int VERSAO = 4;

    private static Banco instancia;

    static synchronized Banco de(Context c) {
        if (instancia == null) instancia = new Banco(c.getApplicationContext());
        return instancia;
    }

    private Banco(Context c) {
        super(c, ARQ, null, VERSAO);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE lugar ("
                + "chave TEXT PRIMARY KEY,"
                + "kind TEXT, tipo TEXT, titulo TEXT, resumo TEXT, historia TEXT,"
                + "lat REAL, lon REAL, metros REAL, forca REAL,"
                + "wikidata TEXT, commons TEXT, foto TEXT, fotos TEXT,"
                + "fontes TEXT, ibge TEXT, curiosidade TEXT, fatos TEXT, titulo_fonte TEXT, endereco TEXT, historico_ruasp TEXT, foto_antiga TEXT, livros TEXT,"
                + "aula TEXT, modo_aula INTEGER, aula_em INTEGER,"
                + "atualizado INTEGER, favorito INTEGER DEFAULT 0)");
        db.execSQL("CREATE INDEX idx_lugar_titulo ON lugar(titulo)");
        db.execSQL("CREATE TABLE meta (chave TEXT PRIMARY KEY, valor TEXT)");
        db.execSQL("CREATE TABLE historico (chave TEXT PRIMARY KEY, quando INTEGER)");
        // Cada ida a uma região guarda o dia: a primeira vez mostra o panorama,
        // as outras focam nas ruas principais.
        db.execSQL("CREATE TABLE regiao (chave TEXT PRIMARY KEY, nome TEXT, visitas INTEGER,"
                + "primeira INTEGER, ultima INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int a, int b) {
        // Atualização sem perder o que já foi baixado: só acrescenta a coluna nova
        try {
            db.execSQL("ALTER TABLE lugar ADD COLUMN endereco TEXT");
        } catch (Exception ignored) {
        }
        try {
            db.execSQL("ALTER TABLE lugar ADD COLUMN historico_ruasp TEXT");
        } catch (Exception ignored) {
        }
        try {
            db.execSQL("ALTER TABLE lugar ADD COLUMN foto_antiga TEXT");
        } catch (Exception ignored) {
        }
        try {
            db.execSQL("ALTER TABLE lugar ADD COLUMN livros TEXT");
        } catch (Exception ignored) {
        }
        try {
            db.execSQL("CREATE TABLE IF NOT EXISTS regiao (chave TEXT PRIMARY KEY, nome TEXT,"
                    + " visitas INTEGER, primeira INTEGER, ultima INTEGER)");
        } catch (Exception ignored) {
        }
    }

    /** ------------------------------------------------------------------ */
    /** Lugar -------------------------------------------------------------- */
    /** ------------------------------------------------------------------ */

    static final class Lugar {
        String chave;
        String kind;
        String tipo;
        String titulo;
        String resumo;
        String historia;
        double lat, lon;
        double metros;
        double forca;
        String wikidata;
        String commons;
        String foto;
        String fotos;
        String fontes;
        String ibge;
        String curiosidade;
        String fatos;
        String tituloFonte;
        String endereco;
        String historicoRuaSP;
        String fotoAntiga;
        String livros;
        String aula;
        int modoAula;
        long aulaEm;
        long atualizado;
        boolean favorito;

        String get(String campo) {
            switch (campo) {
                case "resumo": return resumo;
                case "historia": return historia;
                case "foto": return foto;
                case "fotos": return fotos;
                case "fontes": return fontes;
                case "ibge": return ibge;
                case "curiosidade": return curiosidade;
                case "fatos": return fatos;
                case "endereco": return endereco;
                case "livros": return livros;
                case "aula": return aula;
                case "commons": return commons;
                case "wikidata": return wikidata;
                case "tipo": return tipo;
                default: return null;
            }
        }

        void set(String campo, String valor) {
            switch (campo) {
                case "resumo": resumo = valor; break;
                case "historia": historia = valor; break;
                case "foto": foto = valor; break;
                case "fotos": fotos = valor; break;
                case "fontes": fontes = valor; break;
                case "ibge": ibge = valor; break;
                case "curiosidade": curiosidade = valor; break;
                case "fatos": fatos = valor; break;
                case "endereco": endereco = valor; break;
                case "livros": livros = valor; break;
                case "aula": aula = valor; break;
                case "commons": commons = valor; break;
                case "wikidata": wikidata = valor; break;
                case "tipo": tipo = valor; break;
                default: break;
            }
        }

        double distancia(double lat0, double lon0) {
            return Fontes.distancia(lat0, lon0, lat, lon);
        }

        /** Texto para a notificação: o fato concreto primeiro, depois a aula/resumo. */
        String paraAviso() {
            if (fatos != null && !fatos.trim().isEmpty()) return fatos;
            if (aula != null && !aula.trim().isEmpty()) return aula;
            return resumo == null ? "" : resumo;
        }
    }

    /** Cria ou atualiza a "casca" de um lugar descoberto no raio. */
    void salvarBase(Lugar l) {
        ContentValues v = new ContentValues();
        v.put("chave", l.chave);
        v.put("kind", l.kind);
        v.put("titulo", l.titulo);
        v.put("lat", l.lat);
        v.put("lon", l.lon);
        v.put("metros", l.metros);
        v.put("forca", l.forca);
        v.put("atualizado", System.currentTimeMillis());
        if (l.tipo != null) v.put("tipo", l.tipo);
        getWritableDatabase().insertWithOnConflict("lugar", null, v, SQLiteDatabase.CONFLICT_IGNORE);

        ContentValues u = new ContentValues();
        u.put("metros", l.metros);
        u.put("forca", Math.max(l.forca, 0));
        getWritableDatabase().update("lugar", u, "chave=? AND metros > ?", new String[]{l.chave, String.valueOf(l.metros)});
    }

    void gravar(Lugar l) {
        ContentValues v = new ContentValues();
        v.put("kind", l.kind);
        v.put("tipo", l.tipo);
        v.put("titulo", l.titulo);
        v.put("resumo", l.resumo);
        v.put("historia", l.historia);
        v.put("lat", l.lat);
        v.put("lon", l.lon);
        v.put("metros", l.metros);
        v.put("forca", l.forca);
        v.put("wikidata", l.wikidata);
        v.put("commons", l.commons);
        v.put("foto", l.foto);
        v.put("fotos", l.fotos);
        v.put("fontes", l.fontes);
        v.put("ibge", l.ibge);
        v.put("curiosidade", l.curiosidade);
        v.put("fatos", l.fatos);
        v.put("titulo_fonte", l.tituloFonte);
        v.put("endereco", l.endereco);
        v.put("historico_ruasp", l.historicoRuaSP);
        v.put("foto_antiga", l.fotoAntiga);
        v.put("livros", l.livros);
        v.put("aula", l.aula);
        v.put("modo_aula", l.modoAula);
        v.put("aula_em", l.aulaEm);
        v.put("atualizado", System.currentTimeMillis());
        if (getWritableDatabase().update("lugar", v, "chave=?", new String[]{l.chave}) == 0) {
            v.put("chave", l.chave);
            getWritableDatabase().insert("lugar", null, v);
        }
    }

    /** Limpa um campo de todos os lugares (quando a fonte é desligada). */
    void limparCampo(String campo) {
        String col = campo;
        getWritableDatabase().execSQL("UPDATE lugar SET " + col + "=NULL");
    }

    /** Limpa vários campos de um lugar (para ele ser baixado de novo). */
    void limparCampos(String chave, String... campos) {
        for (String c : campos) limparCampoDaChave(chave, c);
    }

    /** Limpa um campo só de um lugar (para ele ser baixado de novo). */
    void limparCampoDaChave(String chave, String campo) {
        getWritableDatabase().execSQL("UPDATE lugar SET " + campo + "=NULL WHERE chave=?", new Object[]{chave});
    }

    void atualizarCampo(String chave, String campo, String valor) {
        ContentValues v = new ContentValues();
        v.put(campo, valor);
        v.put("atualizado", System.currentTimeMillis());
        getWritableDatabase().update("lugar", v, "chave=?", new String[]{chave});
    }

    void marcarAula(String chave, String aula, int modo) {
        ContentValues v = new ContentValues();
        v.put("aula", aula);
        v.put("modo_aula", modo);
        v.put("aula_em", System.currentTimeMillis());
        getWritableDatabase().update("lugar", v, "chave=?", new String[]{chave});
    }

    void limparAula(String chave) {
        ContentValues v = new ContentValues();
        v.putNull("aula");
        v.put("modo_aula", 0);
        v.put("aula_em", 0);
        getWritableDatabase().update("lugar", v, "chave=?", new String[]{chave});
    }

    Lugar porChave(String chave) {
        if (chave == null) return null;
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM lugar WHERE chave=?", new String[]{chave})) {
            if (c.moveToFirst()) return ler(c);
        }
        return null;
    }

    Lugar porTitulo(String titulo) {
        if (titulo == null) return null;
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT * FROM lugar WHERE titulo=? COLLATE NOCASE LIMIT 1", new String[]{titulo})) {
            if (c.moveToFirst()) return ler(c);
        }
        return null;
    }

    java.util.List<Lugar> proximos(double lat, double lon, int raio, int limite) {
        java.util.List<Lugar> out = new java.util.ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM lugar", null)) {
            while (c.moveToNext()) {
                Lugar l = ler(c);
                if (l.metros > raio * 1.3) continue;
                double d = l.distancia(lat, lon);
                if (d <= raio) {
                    l.metros = d;
                    out.add(l);
                }
            }
        }
        out.sort((a, b) -> Double.compare(b.forca - b.metros / 500.0, a.forca - a.metros / 500.0));
        if (out.size() > limite) return out.subList(0, limite);
        return out;
    }

    java.util.List<Lugar> busca(String termo, int limite) {
        java.util.List<Lugar> out = new java.util.ArrayList<>();
        String q = "%" + (termo == null ? "" : termo.trim()) + "%";
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT * FROM lugar WHERE titulo LIKE ? OR resumo LIKE ? OR historia LIKE ? "
                        + "ORDER BY forca DESC LIMIT " + limite, new String[]{q, q, q})) {
            while (c.moveToNext()) out.add(ler(c));
        }
        return out;
    }

    java.util.List<Lugar> favoritos() {
        java.util.List<Lugar> out = new java.util.ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT * FROM lugar WHERE favorito=1 ORDER BY titulo", null)) {
            while (c.moveToNext()) out.add(ler(c));
        }
        return out;
    }

    void setFavorito(String chave, boolean fav) {
        ContentValues v = new ContentValues();
        v.put("favorito", fav ? 1 : 0);
        getWritableDatabase().update("lugar", v, "chave=?", new String[]{chave});
    }

    int contar() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM lugar", null)) {
            c.moveToFirst();
            return c.getInt(0);
        }
    }

    int contarComHistoria() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM lugar WHERE (historia IS NOT NULL AND historia != '')"
                        + " OR (fatos IS NOT NULL AND fatos != '')", null)) {
            c.moveToFirst();
            return c.getInt(0);
        }
    }

    /** Registra no histórico que esse lugar já foi mostrado (para o resumo do dia). */
    void registrarHistorico(String chave) {
        ContentValues v = new ContentValues();
        v.put("chave", chave);
        v.put("quando", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("historico", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    java.util.List<String[]> historico(int limite) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT h.chave, h.quando, l.titulo FROM historico h LEFT JOIN lugar l ON l.chave=h.chave "
                        + "ORDER BY h.quando DESC LIMIT " + limite, null)) {
            while (c.moveToNext()) {
                out.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
            }
        }
        return out;
    }

    /** ------------------------------------------------------------------ */
    /** Regiões: primeira vez no bairro mostra o panorama ------------------ */
    /** ------------------------------------------------------------------ */

    static final class Regiao {
        String chave;
        String nome;
        int visitas;
        long primeira;
        long ultima;
        boolean primeiraVez;
    }

    /** Marca presença na região e diz se é a primeira vez. */
    Regiao visitarRegiao(String chave, String nome) {
        long agora = System.currentTimeMillis();
        Regiao r = new Regiao();
        r.chave = chave;
        r.nome = nome;
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT visitas, primeira, ultima FROM regiao WHERE chave=?", new String[]{chave})) {
            if (c.moveToFirst()) {
                r.visitas = c.getInt(0);
                r.primeira = c.getLong(1);
                r.ultima = c.getLong(2);
            }
        }
        boolean primeiraVez = r.visitas == 0;
        r.primeiraVez = primeiraVez;
        r.visitas = r.visitas + 1;
        if (r.primeira == 0) r.primeira = agora;
        r.ultima = agora;
        ContentValues v = new ContentValues();
        v.put("chave", chave);
        v.put("nome", nome);
        v.put("visitas", r.visitas);
        v.put("primeira", r.primeira);
        v.put("ultima", r.ultima);
        getWritableDatabase().insertWithOnConflict("regiao", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        return r;
    }

    Regiao regiao(String chave) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT visitas, primeira, ultima, nome FROM regiao WHERE chave=?", new String[]{chave})) {
            if (c.moveToFirst()) {
                Regiao r = new Regiao();
                r.chave = chave;
                r.nome = c.getString(3);
                r.visitas = c.getInt(0);
                r.primeira = c.getLong(1);
                r.ultima = c.getLong(2);
                return r;
            }
        }
        return null;
    }

    private static Lugar ler(Cursor c) {
        Lugar l = new Lugar();
        l.chave = c.getString(c.getColumnIndexOrThrow("chave"));
        l.kind = c.getString(c.getColumnIndexOrThrow("kind"));
        l.tipo = c.getString(c.getColumnIndexOrThrow("tipo"));
        l.titulo = c.getString(c.getColumnIndexOrThrow("titulo"));
        l.resumo = c.getString(c.getColumnIndexOrThrow("resumo"));
        l.historia = c.getString(c.getColumnIndexOrThrow("historia"));
        l.lat = c.getDouble(c.getColumnIndexOrThrow("lat"));
        l.lon = c.getDouble(c.getColumnIndexOrThrow("lon"));
        l.metros = c.getDouble(c.getColumnIndexOrThrow("metros"));
        l.forca = c.getDouble(c.getColumnIndexOrThrow("forca"));
        l.wikidata = c.getString(c.getColumnIndexOrThrow("wikidata"));
        l.commons = c.getString(c.getColumnIndexOrThrow("commons"));
        l.foto = c.getString(c.getColumnIndexOrThrow("foto"));
        l.fotos = c.getString(c.getColumnIndexOrThrow("fotos"));
        l.fontes = c.getString(c.getColumnIndexOrThrow("fontes"));
        l.ibge = c.getString(c.getColumnIndexOrThrow("ibge"));
        l.curiosidade = c.getString(c.getColumnIndexOrThrow("curiosidade"));
        l.fatos = c.getString(c.getColumnIndexOrThrow("fatos"));
        l.tituloFonte = c.getString(c.getColumnIndexOrThrow("titulo_fonte"));
        l.endereco = c.getString(c.getColumnIndexOrThrow("endereco"));
        l.historicoRuaSP = c.getString(c.getColumnIndexOrThrow("historico_ruasp"));
        l.fotoAntiga = c.getString(c.getColumnIndexOrThrow("foto_antiga"));
        l.livros = c.getString(c.getColumnIndexOrThrow("livros"));
        l.aula = c.getString(c.getColumnIndexOrThrow("aula"));
        l.modoAula = c.getInt(c.getColumnIndexOrThrow("modo_aula"));
        l.aulaEm = c.getLong(c.getColumnIndexOrThrow("aula_em"));
        l.atualizado = c.getLong(c.getColumnIndexOrThrow("atualizado"));
        l.favorito = c.getInt(c.getColumnIndexOrThrow("favorito")) == 1;
        return l;
    }
}
