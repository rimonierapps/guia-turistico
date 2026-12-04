# Guia Turístico

Guia de bolso que conta a história do lugar onde você está, em segundo plano,
pelo GPS do celular.

- **GPS em segundo plano**: serviço em primeiro plano com aviso permanente.
- **Raio de 500 m** para ruas e pontos; **tolerância de 1 a 3 km** para bairro e cidade.
- **Fatos concretos**: ano, data, nome e número — do Wikidata, da Wikipédia e do
  OpenStreetMap. Nada de farofa genérica em ponto turístico.
- **Primeira vez no bairro** mostra o panorama; voltando, o foco vai para as ruas
  principais (há registro das visitas por região).
- **Ao abrir o celular a informação já está lá**: tudo é baixado antes e fica num
  banco local.
- **Campo no topo** com a rua/bairro/cidade atual; editar e apertar Enter pesquisa
  qualquer lugar do mundo (também serve de teste).
- **Mapa**: OpenStreetMap (sem chave).
- **IA opcional** em três modos: Convencional (Wikipédia, grátis), Inteligente
  (DeepSeek Flash, custo baixo) e Profunda (cruza fontes). O app funciona
  normalmente sem nenhuma chave de IA.

## Fontes

Wikipédia · Wikidata · OpenStreetMap · Wikimedia Commons · IBGE.
IPHAN, CONDEPHAAT, Swarm e Foursquare ficam como opção futura (sem API aberta
ou com chave paga).

## Build

Push na `main` → GitHub Actions compila, publica o APK em Releases e envia pelo
Telegram (`TELEGRAM_TOKEN` / `TELEGRAM_CHAT_ID`).

Pacote Android: `br.rimonier.guiaturistico` · APK `GuiaTuristico-vN.apk`.

## Fontes

Ver [FONTES.md](FONTES.md): quais das 100 fontes estão no app, quais são grátis,
quais são pagas e quais só funcionam por pesquisa web.
