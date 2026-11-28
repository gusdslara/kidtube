# KidTube

Feed de vídeos **seguro para crianças**, para Android TV / Fire TV e celular Android.
Os pais escolhem exatamente o que entra (links do YouTube ou vídeos salvos no aparelho) e
organizam tudo em **canais numerados**, como uma TV a cabo. A criança não vê busca do
YouTube, recomendações nem comentários: só o que foi adicionado.

> Antes se chamava **MeuTube** / KidsTV. O nome visível passou a ser **KidTube**; o
> identificador do pacote continua `com.kidstv.app` para que a atualização não apague
> os dados de quem já tem o app instalado.

## O que o app faz

**Na TV (Android TV / Fire TV, controle remoto)**
- Feed de vídeos, busca local, histórico de assistidos.
- Canais/playlists numerados: `Canal +` / `Canal -`, digitar o número do canal e **Guia**.
- Trava parental com senha (PIN) para sair do modo criança e mexer nas configurações.
- **Painel dos Pais pelo celular**: a TV mostra um QR Code; no navegador do celular dá para
  colar URLs do YouTube, enviar vídeos do celular e gerenciar canais. A TV sobe um
  servidor local (NanoHTTPD) e se anuncia na rede via NSD (`_kidstv._tcp`).
- Controle do espaço de armazenamento da TV para os vídeos enviados.

**Área dos pais (sempre com a senha/PIN)**
- **Buscar no YouTube** dentro do app (sem chave de API), no celular, na TV e no painel web pelo QR Code.
  Cada resultado pode ser só **adicionado** (toca por streaming) ou **adicionado e baixado**
  (salvo no aparelho em até 720p; quando existe o arquivo, o app sempre toca o baixado).
  Vídeos baixados têm um selo de download no canto inferior direito da miniatura.
- **Gostos da criança**: o que ela marcou com gostei / não gostei, mais assistidos, o que costuma pular,
  tempo assistido e interesses percebidos.
- A sessão dos pais expira sozinha após 10 minutos sem uso ou ao travar a tela.

**Recomendação para a criança**
- O Início é ordenado por um algoritmo local (nada sai do aparelho) que combina gostei/não gostei,
  vídeos assistidos até o fim, repetidos ou pulados, semelhança de título e canal, novidade e anti-repetição.
  A fila automática pula vídeos marcados com "não gostei".

> Limitação: o YouTube não libera download de vídeos marcados como "feito para crianças"
> (muitos desenhos e músicas infantis). Esses continuam disponíveis por streaming e o app avisa.

**No celular**
- Mesmo catálogo, canais e histórico, com trava de tela.
- **Conectar TV**: acha a TV na rede (ou pelo endereço, ex. `http://192.168.1.50:8787`) e
  manda vídeos para tocar lá.
- **Espelhar na TV**: atalho para Miracast/Smart View e modo "Só lista no celular",
  que mostra o vídeo no display externo.

## Tecnologia

Kotlin + Jetpack Compose (Material 3), Room (banco local), Media3/ExoPlayer para vídeos
locais e baixados, player do YouTube embutido para streaming, NewPipeExtractor (busca e download
do YouTube, licença GPLv3), OkHttp, Coil, ZXing (QR Code), NanoHTTPD (painel web).
`minSdk 26`, `targetSdk 35`. Interface em português.

```
app/src/main/java/com/kidstv/app/
├── data/        Room (vídeos, playlists, histórico), repositório, PIN dos pais, armazenamento
├── player/      player do YouTube, player local, display externo (espelhamento)
├── server/      servidor local da TV, cliente do celular, HTML do Painel dos Pais
├── ui/tv/       interface de TV (D-pad)
├── ui/mobile/   interface de celular
└── ui/components, ui/theme, util/
```

## Compilar e instalar

Requer JDK 17 e Android SDK (o caminho vai em `local.properties`, que não é versionado).

```sh
./gradlew assembleDebug              # APK em app/build/outputs/apk/debug/
./gradlew testDebugUnitTest          # testes unitários
KIDTUBE_LIVE_TESTS=true ./gradlew testDebugUnitTest --tests '*YouTubeServiceLiveTest*'  # busca/download real
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Na Fire TV, o app aparece em **Seus apps** com o nome KidTube.
