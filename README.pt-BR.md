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
- **Configurar a TV pelo celular em um minuto** (*Configurar c/ Celular*, com a senha; uma TV sem
  vídeos já abre nela). Dois jeitos, ambos pelo Wi-Fi de casa:
  - **Copiar do celular da criança**: no celular, *Pais › Ajustes › Copiar biblioteca para a TV*
    acha a TV (NSD, ou pelo endereço), pede a senha dos pais da TV e copia os vídeos do YouTube, os
    canais na ordem e, se quiser, as curtidas e os ajustes dos pais (mesma senha, limite de espaço,
    qualidade no 4G). Vídeos casam pelo id do YouTube e canais pelo nome: copiar duas vezes não duplica
    nada, e nada da TV é apagado. Downloads não são copiados: a TV toca pela internet ou, se pedir,
    baixa as cópias dela. Vídeos salvos só no celular ficam nele.
  - **QR Code para qualquer celular**: abre uma página servida pela TV (NanoHTTPD), com a senha da TV:
    buscar no YouTube, colar vários links de uma vez, escolher ou criar um canal, enviar vídeos do
    celular, gerenciar canais e espaço. No Android da criança, a mesma página oferece abrir o KidTube
    e copiar a biblioteca dele.
  A TV liga o servidor local ao abrir essa tela e se anuncia na rede via NSD (`_kidstv._tcp`).
- Controle do espaço de armazenamento da TV para os vídeos enviados.

**Área dos pais (sempre com a senha/PIN)**
- **Buscar no YouTube** dentro do app (sem chave de API), no celular, na TV e no painel web pelo QR Code.
  Cada resultado pode ser só **adicionado** (toca por streaming) ou **adicionado e baixado**
  (salvo no aparelho em até 720p; quando existe o arquivo, o app sempre toca o baixado).
  Vídeos baixados têm um selo de download no canto inferior direito da miniatura.
- **Gostos da criança**: o que ela marcou com gostei / não gostei, mais assistidos, o que costuma pular,
  tempo assistido e interesses percebidos.
- A sessão dos pais expira sozinha após 10 minutos sem uso ou ao apagar a tela. Cinco PINs errados
  bloqueiam novas tentativas por 30 segundos; o PIN fica guardado com hash PBKDF2.

**Recomendação para a criança**
- O Início é ordenado por um algoritmo local (nada sai do aparelho; os pais podem copiar as curtidas
  para a própria TV) que combina gostei/não gostei,
  vídeos assistidos até o fim, repetidos ou pulados, semelhança de título e canal, novidade e anti-repetição.
  A fila automática pula vídeos marcados com "não gostei".

**Sem anúncios, quase qualquer vídeo.** Desde a 2.0 o KidTube extrai os streams sozinho
(NewPipeExtractor e, quando o NewPipe é recusado, os clientes do app do YouTube para iPhone/Android) e
toca no próprio player (Media3), até 1080p no Wi-Fi e 480p nos dados móveis. Os mesmos streams servem
para baixar.

**Vídeos "feito para crianças" também (desde a 2.1).** O YouTube só entrega esses vídeos a players
que provam ser legítimos (um PO token do BotGuard do Google), e só via SABR, o protocolo de streaming
do player web. As URLs comuns param nos primeiros ~4 MB. Para esses vídeos, o KidTube abre por alguns
segundos o player mobile do próprio YouTube numa WebView escondida e sem som. Ele copia a sessão de
streaming que esse player inicia (URL SABR, PO token e dados do cliente), fecha a página e toca o vídeo
com o seu próprio cliente SABR no mesmo player Media3, até 1080p. O download funciona do mesmo jeito.
Se o player do YouTube não conseguir iniciar (por exemplo, numa WebView antiga demais), o vídeo volta a
tocar no player incorporado do YouTube, como na 2.0.

**No celular**
- Mesmo catálogo, canais e histórico, com trava de tela.
- **Conectar TV**: acha a TV na rede (ou pelo endereço, ex. `http://192.168.1.50:8787`) e
  manda vídeos para tocar lá. **Copiar biblioteca para a TV** manda o catálogo do celular para uma
  TV com KidTube.
- **Espelhar na TV**: atalho para Miracast/Smart View e modo "Só lista no celular",
  que mostra o vídeo no display externo.

## Tecnologia

Kotlin 2.4, Jetpack Compose (Material 3), Hilt, Room, DataStore, WorkManager, Media3/ExoPlayer,
NewPipeExtractor (GPLv3), OkHttp, Coil 3, ZXing (QR Code), NanoHTTPD (painel web).
`minSdk 26`, `targetSdk 36`, `compileSdk 37`. Interface em português.

O código é dividido em módulos `core:*` (modelo, banco, preferências, extração do YouTube, dados,
downloads, player, rede, design) e `feature:*` (início da criança, área dos pais, modo TV, telas de
celular e de TV); a estrutura completa está no [README em inglês](README.md#tech) e o plano em
[`docs/MODERNIZATION.md`](docs/MODERNIZATION.md).

## Compilar e instalar

Requer JDK 21 ou mais novo para rodar o Gradle (o app gera bytecode Java 17) e o Android SDK com a
plataforma `android-37.2` (o caminho vai em `local.properties`, que não é versionado).

```sh
./gradlew assembleDebug              # com.kidstv.app.debug, instala ao lado do app de verdade
./gradlew testDebugUnitTest          # testes unitários (Robolectric para migrações e DataStore)
./gradlew spotlessCheck lintDebug    # ktlint e Android Lint, como no CI
KIDTUBE_LIVE_TESTS=true ./gradlew :core:youtube:testDebugUnitTest --tests '*Live*'  # YouTube real
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Na Fire TV, o app aparece em **Seus apps** com o nome KidTube.
