# Release DEV Motorista — 09/12/2026

Preparação local de bina-client#12 no worktree `C:/ambdes/Projetos/bina/.wt-motorista-release-20261209`, branch `release/motorista-dev-20261209`, base `64d4e612bc676babd7bb50d0ec6592c48214bcda`.

**Preview técnico instalável para publicação separada em DEV, com login Google desabilitado; não é piloto OAuth funcional.** O Google Web Client ID continua vazio no BuildConfig gerado. Console Google bloqueado por login; não há cliente Android DEV verificado nem autorização para inferir audience web existente. Nenhuma flag do servidor foi ativada. Não houve publicação anterior de APK Motorista. GitHub, deploy e link público de download ficam com Hermes; esta execução fez somente preparação desktop/build/teste e commit local.

## Alteração mínima

- Apenas `motorista/build.gradle`: googleid `1.2.1` → `1.1.1`, versionCode `1` → `2`, versionName `0.1.0-dev` → `0.1.1-dev`.
- Preservados applicationId `br.com.bomgas.bina.motorista.dev`, rótulo `Bina Motorista DEV`, Credentials e Credentials Play Services Auth `1.6.0`, AGP `8.9.3`, wrapper e configuração/versões do coletor `:app`.
- Nenhuma alteração de fontes/testes ou comportamento de nonce, token, 401, 429 ou rotação. A troca de dependência não criou teste artificial do Gradle. Reexecutadas as interfaces já cobertas pelas suítes existentes; histórico RED/GREEN funcional em [motorista-acesso-validacao.md](motorista-acesso-validacao.md) e [motorista-429-red-green.txt](motorista-429-red-green.txt).

## Evidência oficial da dependência

Downloads HTTPS com HTTP 200 diretamente de `dl.google.com` em 09/12/2026:

- [maven-metadata.xml](https://dl.google.com/dl/android/maven2/com/google/android/libraries/identity/googleid/googleid/maven-metadata.xml): lista `1.1.1` sem sufixo de prévia; latest/release continuam `1.2.1`, lastUpdated `20260916161113`. A escolha não veio de snippet de busca.
- [POM 1.1.1](https://dl.google.com/dl/android/maven2/com/google/android/libraries/identity/googleid/googleid/1.1.1/googleid-1.1.1.pom): packaging AAR; dependências declaradas Credentials `1.3.0-beta01`, Kotlin stdlib e stdlib-jdk8 `1.8.0`. SHA-256 `02748e4194bbe52d389f934c538355c35fa17facd53724c232b47d7690479773`.
- [AAR 1.1.1](https://dl.google.com/dl/android/maven2/com/google/android/libraries/identity/googleid/googleid/1.1.1/googleid-1.1.1.aar): 91.755 bytes, SHA-256 `0299fc0e5218b5c76623ef8cbebb9fbd164d03ed4b487b418de9a34f2be98db9`. Manifest declara minSdk 21. `jar tf` confirma ausência de `aar-metadata.properties`; essa ausência **não comprova requisitos de AGP**. A compatibilidade neste projeto foi verificada pelos gates Gradle abaixo.

`javap` no `classes.jar` extraído confirmou construtor e métodos de `GetGoogleIdOption.Builder` usados pelo provider: `setServerClientId(String)`, `setNonce(String)`, `setFilterByAuthorizedAccounts(boolean)`, `setAutoSelectEnabled(boolean)`, `build()`. Confirmou também `GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL`, `createFrom(Bundle)` e `getIdToken()`. `javap -v` em GoogleIdTokenCredential mostra `kotlin.Metadata mv=[1,9,0]`.

A resolução real debugRuntimeClasspath selecionou googleid `1.1.1`, Credentials e Credentials Play Services Auth `1.6.0`; a dependência transitiva Credentials `1.3.0-beta01` foi elevada a `1.6.0`. Kotlin stdlib resolveu `2.1.20`. Não houve evidência causal que exigisse mudar AndroidX.

Os clientes HTTPS web/PowerShell/curl falharam inicialmente por acesso/transporte local; os arquivos oficiais foram obtidos por `urllib.request`, sem desativar validação TLS. A primeira invocação do Gradle foi impedida pelo sandbox no lock do cache; a repetição com permissão de build local passou. Nenhum perfil, `.env`, credencial, keystore privado ou OAuth real foi lido/configurado.

## Validação executada

TEMP e TMP definidos em cada comando Gradle como `C:/Users/ferna/AppData/Local/hermes/cache/scratch`. SDK local já configurado. Comandos executados na raiz do worktree:

```powershell
.\gradlew.bat :motorista:dependencies --configuration debugRuntimeClasspath --console=plain
.\gradlew.bat :motorista:compileDebugJavaWithJavac :app:compileDebugJavaWithJavac :motorista:testDebugUnitTest :app:testDebugUnitTest :motorista:assembleDebug :app:assembleDebug :motorista:lintDebug :app:lintDebug --rerun-tasks --console=plain
git diff --check
```

Dependências: exit 0, BUILD SUCCESSFUL in 15s, 1 tarefa executada. Gates: exit 0, **BUILD SUCCESSFUL in 56s, 96 tarefas executadas**; sem FROM-CACHE. Há oito linhas UP-TO-DATE de tarefas auxiliares sem ações (`preBuild`, `preDebugBuild`, `preDebugUnitTestBuild` e `generateDebugAssets` dos dois módulos); compile, testes e análises lint foram executados novamente. Compilação/typecheck javac das fontes e testes dos dois módulos executada. `checkDebugAarMetadata`, dex e empacotamento passaram. Não foi atualizado o toolchain global.

Contagens extraídas separadamente dos atributos tests/failures/errors/skipped de `TEST-*.xml` em `<módulo>/build/test-results/testDebugUnitTest/`:

| Módulo | Suítes | Testes | Falhas | Erros | Skips |
| --- | ---: | ---: | ---: | ---: | ---: |
| `:motorista` | 4 | 32 | 0 | 0 | 0 |
| `:app` | 15 | 82 | 0 | 0 | 0 |

Motorista: AccessFlowTest 12, CredentialAttemptTest 3, EncryptedStoreTest 2 e HttpApiTest 15. Os 114 casos são a soma de dois módulos, não 114 exclusivos do Motorista.

Lint XML: motorista **0 erros / 5 avisos** (CredentialManagerMisuse 1, MissingApplicationIcon 1, SetTextI18n 3); app **0 erros / 51 avisos**. Javac informou uso/override de API obsoleta nos dois módulos. Os avisos permanecem reais e não foram suprimidos. Console completo conferido: nenhuma linha `e:`, `incompatible version of Kotlin` ou `binary version of its metadata`. O erro real de metadados 2.4.0 versus 2.1.0 registrado no relatório anterior foi resolvido nesta configuração, sem enfraquecer lint ou mudar AGP.

Logs e downloads locais, ignorados pelo Git: `motorista/build/release-validation/{dependencies.log,gates.log,maven-metadata.xml,googleid-1.1.1.pom,googleid-1.1.1.aar,classes.jar}`. Relatórios de lint em `<módulo>/build/reports/lint-results-debug.{xml,html}`. Esta validação substitui a pendência de metadados Kotlin do histórico anterior para este build.

## APK e entrega para Hermes

- Caminho: `C:/ambdes/Projetos/bina/.wt-motorista-release-20261209/motorista/build/outputs/apk/debug/motorista-debug.apk`.
- Variante debug; 4.670.910 bytes; SHA-256 `4f4acf3ac0deb0ac9c41eb1b70fa5657f3ba84105c65bad4844d8311c661874e`.
- `output-metadata.json` e manifest mesclado conferidos: applicationId `br.com.bomgas.bina.motorista.dev`, versionCode **2**, versionName **0.1.1-dev**. Rótulo preservado. BuildConfig: `GOOGLE_WEB_CLIENT_ID = ""`.
- Hermes deve disponibilizar download separado e devolver o link DEV. **Não reutilizar endpoint updater nem metadados de `:app`**. Nenhum APK, `.idea` ou saída de build integra o commit.

Não houve SSH, push, GitHub, deploy ou ativação de servidor. Publicação e link público seguem pendentes com Hermes. Sem instalação em dispositivo, testes instrumentados, Google real ou homologação de Android Keystore; os testes JVM não comprovam esses itens. Cliente Android DEV, audience web autorizada e homologação OAuth continuam pendentes antes de qualquer piloto funcional.

Diff revisado e `git diff --check` sem erros antes do commit. O SHA completo do commit local acompanha a entrega, sem autorreferência neste documento.
