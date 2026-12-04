# Fontes de pesquisa histórica — plano do Guia Turístico

> Lista recebida em **04/12/2026**: 100 fontes em 7 grupos, com ordem prioritária
> de integração e critérios de pesquisa. Este arquivo diz, para cada uma, o que
> já está no app, o que dá para fazer (grátis) e o que **não dá** (pago ou sem
> API aberta).
>
> **Regra**: integrar fonte nova é tarefa anotada — só entra com autorização.

## Estado no app (v10)

### Já integrado e funcionando

| Fonte | Como é usada |
|---|---|
| Wikipédia / MediaWiki (#1) | resumo, história, fatos datados |
| Wikidata (#2) | datas, fotos, eventos ligados, Commons |
| OpenStreetMap / Overpass (#3) | ruas, bairros, limites, tipos de ponto |
| Wikimedia Commons (#12) | fotos e galeria |
| Nominatim (#7) | endereço oficial do ponto *(v10)* |
| OpenTripMap (#4) | pontos turísticos e históricos ao redor *(v10, com chave grátis)* |
| GeoNames (#6) | nomes antigos/alternativos, população *(v10, com usuário grátis)* |
| IBGE Cidades (#36) | município, UF, mesorregião |

### Fáceis de integrar (API grátis / base aberta)

- **Hurricane/OpenHistoricalMap (#9)** — mapa histórico; precisa de cadastro.
- **DBpedia (#18)**, **Wikivoyage (#17)** — bases abertas, ligadas à Wikipédia.
- **World Historical Gazetteer (#5)** — nomes históricos de lugares.
- **Europeana (#76)**, **Internet Archive (#77)**, **Open Library (#79)**,
  **Google Books (#78)**, **Library of Congress (#80)**, **DPLA (#81)**,
  **Smithsonian (#82)**, **Gallica (#83)**, **Trove (#84)** — acervos com API.
- **Old Maps Online (#91)**, **NYPL Digital (#95)** — mapas antigos.
- **OpenAlex (#98)**, **Crossref (#99)** — pesquisa acadêmica.

### Precisa de chave paga (ou cadastro com limite)

- **Google Places (#8)**, **Foursquare (#20)**, **Geoapify (#19)** — cobram por uso.
- **Brave (#21)**, **Exa (#22)**, **Tavily (#23)**, **Serper (#24)**,
  **SerpAPI (#25)**, **Firecrawl (#30)**, **Perplexity (#32)**, **You.com (#33)** —
  são **motores de busca** (os mesmos que eu uso aqui no chat). Servem para achar
  notícia/fato que não está em base nenhuma; têm plano grátis limitado.
- **Jina Reader (#31)** — gratuito para ler páginas; útil para texto corrido.

### Sem API aberta (só pesquisa web, ler e citar)

- **Brasileiras (#37–#60)**: IPHAN, Hemeroteca Digital (BN), Brasiliana, SIAN,
  CPDOC/FGV, IHGSP, Dicionário de Ruas (SP), GeoSampa, CONDEPHAAT,
  São Paulo Antiga, MuseusBr, arquivos municipais e estaduais, portais de
  prefeituras.
- **Argentina e América Latina (#61–#75)**: Arquivo General de la Nación,
  Biblioteca Nacional Mariano Moreno, Hemeroteca Argentina, Memoria Chilena,
  Biblioteca Nacional do Uruguai/Colômbia, Hispánica, INAH México, Cervantes.
- **Internacionais (#85–#90, #96, #97, #100)**: HathiTrust, British History
  Online, National Archives UK, Chronicling America, Google News Archive,
  Newspapers.com, Google Scholar, SciELO, JSTOR.

**Nota técnica**: #35 Common Crawl, #26 Google, #27 Bing e #28 DuckDuckGo não têm
API aberta para app de terceiro — só por motor de busca pago ou raspagem (que
costuma ser bloqueada).

## Como integrar sem gastar

1. **API grátis com cadastro**: pedir ao usuário a chave (OpenTripMap e GeoNames
   já têm tela no app: 🔎 Fontes → Configurar).
2. **Sem API**: usar os motores de busca do próprio agente (Brave, Exa, Tavily…)
   para achar o fato, ler a página e **citar o link** — cache no banco para não
   repetir.
3. **Sempre citar a fonte** no card do fato (o app já guarda fonte por fato).

## Critérios de pesquisa (acordados)

- Pesquisar pelo GPS; identificar rua, avenida, bairro e município.
- Acontecimentos históricos no raio escolhido (100 m a 100 km).
- Antigas denominações dos locais.
- Personagens históricos associados.
- Batalhas, revoluções e acontecimentos políticos.
- Fundação e desenvolvimento das cidades.
- Edifícios históricos, **inclusive os demolidos**.
- Acontecimentos culturais e sociais.
- Fotografias e mapas antigos.
- Jornais históricos.
- Idioma original + tradução para português.
- Cruzar fontes independentes.
- Descrições aprofundadas com datas, personagens, contexto e consequências.
- Links das fontes consultadas.
- **Não inventar** (IA só resume o que a fonte diz).
- Cache para não repetir consulta.
- Priorizar API grátis e base aberta; pesquisa web quando não houver API.

## Próximos passos sugeridos (aguardando autorização)

- [ ] **IPHAN / CONDEPHAAT**: ler as páginas oficiais e guardar o tombamento.
- [ ] **Hemeroteca Digital (BN)**: busca por nome de rua + ano; trazer a manchete.
- [ ] **Dicionário de Ruas (SP)**: nome antigo da rua e quem ela homenageia.
- [ ] **Europeana / Internet Archive / Gallica**: fotos antigas do lugar.
- [ ] **OpenHistoricalMap**: como o lugar era no passado.
- [ ] **Motores de busca (Brave/Exa/Tavily)**: quando nada achar, pesquisar e citar.
