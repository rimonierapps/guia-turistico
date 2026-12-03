package br.rimonier.guiaturistico;


import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * A "aula de história" gerada por IA — opcional.
 *
 * Convencional: não usa IA (texto direto da Wikipédia, grátis).
 * Inteligente:  DeepSeek Flash organiza a informação como uma aula. Custo baixo.
 * Profunda:     a IA recebe todas as fontes coletadas e contextualiza.
 *
 * O app funciona normalmente sem chave e sem provedor de IA.
 */
final class Assistente {

    private Assistente() {}

    private static final String PROMPT_INTELIGENTE =
            "Você é um guia turístico brasileiro apaixonado, que conta a história dos lugares como uma aula curta e envolvente. "
                    + "Use SOMENTE as informações do material fornecido; se faltar dado, não invente. "
                    + "Escreva em português do Brasil, com calor humano, em 3 a 4 parágrafos curtos (no máximo 1.400 caracteres no total). "
                    + "Comece dizendo o que é o lugar e onde fica. Depois conte o que há de mais marcante na sua história e na sua vida hoje. "
                    + "Feche com uma curiosidade prática para quem está ali agora. Não use listas nem títulos; só prosa.";

    private static final String PROMPT_PROFUNDA =
            "Você é um historiador e guia cultural brasileiro. A partir do material fornecido, escreva uma aula de história "
                    + "contextualizada em 4 a 6 parágrafos (máximo 2.400 caracteres), tratando, quando os dados permitirem: "
                    + "história, política, economia, arquitetura e cultura. Relacione o lugar com o bairro e a cidade. "
                    + "Use SOMENTE o material fornecido; não invente datas nem fatos. Português do Brasil, prosa envolvente, "
                    + "sem listas e sem títulos.";

    private static final String PROMPT_ENDERECO =
            "Você é um professor de história e geografia brasileiro, interessado em política, economia e fatos "
                    + "históricos concretos. Para o ENDEREÇO informado (rua, bairro, cidade e coordenadas), conte o "
                    + "que aconteceu ali: cite NOMES de pessoas relevantes, DATAS exatas e eventuais episódios "
                    + "marcantes, como quem escreveu documentos importantes naquele local, quem morou ali, "
                    + "qual prédio existe hoje. Exemplos do nível de detalhe esperado: \"Fato específico, em 1938, "
                    + "com nome de quem estava presente\"; \"semana cultural de 1922 com os nomes dos participantes\"; "
                    + "\"rua onde houve um atentado, em tal dia de tal ano\". Escreva 3 a 5 parágrafos (até 1.800 "
                    + "caracteres), sem listas e sem títulos. Se não souber de um acontecimento, diga que não há "
                    + "registro; nunca invente nome, data ou número.";

    private static final String SISTEMA =
            "Regras: responda em português do Brasil; nunca invente fatos, datas, nomes ou números que não estejam no material; "
                    + "se o material for insuficiente, diga o que é de fato conhecido e nada mais; "
                    + "escreva como quem conversa com um amigo curioso.";

    /** Gera a aula. Retorna null se o modo for convencional, sem chave ou em falha. */
    static String gerar(Prefs p, Banco.Lugar l, Banco.Lugar bairro, Banco.Lugar cidade, int modo) {
        if (modo == Prefs.MODO_CONVENCIONAL) return null;
        if (!p.temChaveIA()) return null;
        try {
            String material = material(l, bairro, cidade, modo);
            String instrucao = modo == Prefs.MODO_PROFUNDA ? PROMPT_PROFUNDA : PROMPT_INTELIGENTE;
            if (modo == Prefs.MODO_PROFUNDA) instrucao = PROMPT_ENDERECO;
            String prompt = instrucao + "\n\nMATERIAL:\n" + material;
            return chamar(p, prompt);
        } catch (Exception e) {
            Log.d("IA" + ": " + e);
            return null;
        }
    }

    static String material(Banco.Lugar l, Banco.Lugar bairro, Banco.Lugar cidade, int modo) {
        StringBuilder sb = new StringBuilder();
        sb.append("LUGAR: ").append(l.titulo).append("\n");
        sb.append("TIPO: ").append(l.tipo == null ? "ponto de interesse" : l.tipo).append("\n");
        sb.append("DISTÂNCIA DE VOCÊ: ").append(ServicoGuia.distTexto(l.metros)).append("\n");
        if (l.resumo != null) sb.append("RESUMO DA WIKIPÉDIA: ").append(l.resumo).append("\n");
        if (l.historia != null) {
            int lim = modo == Prefs.MODO_PROFUNDA ? 6000 : 3000;
            sb.append("HISTÓRIA (WIKIPÉDIA): ").append(l.historia.length() > lim
                    ? l.historia.substring(0, lim) : l.historia).append("\n");
        }
        if (l.curiosidade != null) sb.append("DADOS DO MAPA: ").append(l.curiosidade).append("\n");
        if (l.ibge != null) sb.append("IBGE: ").append(l.ibge).append("\n");
        if (bairro != null && !bairro.chave.equals(l.chave)) {
            sb.append("\nBAIRRO: ").append(bairro.titulo).append("\n");
            if (bairro.resumo != null) sb.append("RESUMO: ").append(bairro.resumo).append("\n");
            if (bairro.historia != null) {
                int lim = modo == Prefs.MODO_PROFUNDA ? 3000 : 1500;
                sb.append("HISTÓRIA: ").append(bairro.historia.length() > lim
                        ? bairro.historia.substring(0, lim) : bairro.historia).append("\n");
            }
        }
        if (cidade != null && !cidade.chave.equals(l.chave)) {
            sb.append("\nCIDADE: ").append(cidade.titulo).append("\n");
            if (cidade.resumo != null) {
                int lim = modo == Prefs.MODO_PROFUNDA ? 1500 : 600;
                sb.append("RESUMO: ").append(cidade.resumo.length() > lim
                        ? cidade.resumo.substring(0, lim) : cidade.resumo).append("\n");
            }
        }
        return sb.toString();
    }

    static String chamar(Prefs p, String prompt) throws Exception {
        JSONObject corpo = new JSONObject();
        corpo.put("model", p.modeloIA());
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", SISTEMA));
        msgs.put(new JSONObject().put("role", "user").put("content", prompt));
        corpo.put("messages", msgs);
        corpo.put("temperature", 0.6);
        corpo.put("max_tokens", 900);
        corpo.put("stream", false);

        String endereco = p.enderecoIA();
        if (endereco.endsWith("/")) endereco = endereco.substring(0, endereco.length() - 1);
        String url = endereco.endsWith("/chat/completions") ? endereco
                : endereco + "/chat/completions";

        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        c.setRequestProperty("Authorization", "Bearer " + p.chaveIA());
        c.setRequestProperty("Accept", "application/json");
        c.setConnectTimeout(20000);
        c.setReadTimeout(120000);
        c.setDoOutput(true);
        try {
            try (OutputStream os = c.getOutputStream()) {
                os.write(corpo.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            java.io.InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
            }
            String texto = bos.toString("UTF-8");
            if (code >= 400) {
                Log.d("IA http " + code + ": " + texto.substring(0, Math.min(300, texto.length())));
                return null;
            }
            JSONObject o = new JSONObject(texto);
            JSONArray escolhas = o.optJSONArray("choices");
            if (escolhas == null || escolhas.length() == 0) return null;
            String resposta = escolhas.getJSONObject(0).optJSONObject("message").optString("content", "");
            resposta = resposta.trim();
            return resposta.isEmpty() ? null : resposta;
        } finally {
            c.disconnect();
        }
    }

    /**
     * O pedido pronto, como um professor de história diria: GPS, rua, bairro e
     * cidade com nome de pessoas e datas. Serve para a IA e para o Hermes no
     * Telegram.
     */
    static String pedidoHistorico(android.content.Context c, Banco.Lugar l) {
        Banco bd = Banco.de(c);
        Banco.Lugar bairro = null, cidade = null;
        try {
            java.util.Map<String, Fontes.Disp> ex = Fontes.buscarLugarConteiner(l.lat, l.lon);
            if (ex.get("bairro") != null) bairro = bd.porChave(ex.get("bairro").chave);
            if (ex.get("cidade") != null) cidade = bd.porChave(ex.get("cidade").chave);
        } catch (Exception e) {
            Log.d("pedido: " + e);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Sou professor de história e geografia e estou em campo.\n");
        sb.append("LOCAL: ").append(l.titulo).append("\n");
        if (bairro != null) sb.append("BAIRRO: ").append(Fontes.limparNome(bairro.titulo)).append("\n");
        if (cidade != null) sb.append("CIDADE: ").append(cidade.titulo).append("\n");
        sb.append("COORDENADAS: ").append(String.format(java.util.Locale.US, "%.5f, %.5f", l.lat, l.lon)).append("\n");
        sb.append("Endereço: https://www.openstreetmap.org/?mlat=").append(l.lat)
                .append("&mlon=").append(l.lon).append("\n\n");
        sb.append("Pesquise os fatos históricos deste ponto e responda como um professor de história: "
                + "nomes de pessoas relevantes, datas exatas e episódios marcantes que aconteceram aqui "
                + "(documentos redigidos, moradores, inaugurações, eventos políticos). "
                + "Nada de generalidades: quero nome, data e o que aconteceu. "
                + "Se não houver registro, diga explicitamente que não há.");
        if (l.fatos != null && !l.fatos.isEmpty()) {
            sb.append("\n\nO que já sabemos:\n").append(l.fatos);
        }
        return sb.toString();
    }

    /** Testa a chave: devolve null se deu certo, ou uma mensagem curta do que falhou. */
    static String testar(Prefs p) {
        if (!p.temChaveIA()) return "Nenhuma chave cadastrada.";
        try {
            String r = chamar(p, "Responda apenas: ok");
            if (r == null) return "A API não respondeu. Confira a chave e a internet.";
            return null;
        } catch (Exception e) {
            return "Falha: " + e.getClass().getSimpleName();
        }
    }
}
