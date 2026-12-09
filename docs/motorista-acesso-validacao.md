# Validação local — Motorista Android #12

Data: 09/12/2026. Worktree exclusivo `.wt-motorista-android`, branch `feat/motorista-acesso-android`, base `270af38718a448cf36393379485455612f034cd5`. Retomado o parcial existente por autorização do mantenedor; revisão local pelo executor, com revisão independente de Hermes ainda pendente. Implementação/configuração/roteiro: [motorista-acesso-android.md](motorista-acesso-android.md).

## Resultado executado

### Correção delimitada de 429 sobre o HEAD 734d2ab5cf92e4f3a8dce5a9dbf6846ceebe0956

Executada em 09/12/2026, na mesma branch/worktree. Prova textual preservada em [motorista-429-red-green.txt](motorista-429-red-green.txt): dois testes novos em HttpApiTest, com transporte ServerSocket e AccessFlow reais, falharam antes da correção (HTML e vazio com `Retry-After: 120`: esperado RATE_LIMITED, recebido NETWORK). A mesma seleção passou após tratar 429 antes do parsing. O status e o prazo agora independem do corpo; nenhuma validação de sucesso 2xx foi relaxada. AccessFlow não precisou de alteração.

Comando final real, com SDK existente e TEMP/TMP em `C:/Users/ferna/AppData/Local/hermes/cache/scratch`:

```powershell
.\gradlew.bat :motorista:testDebugUnitTest :app:testDebugUnitTest :motorista:assembleDebug :app:assembleDebug --rerun-tasks --console=plain
```

Exit 0, **BUILD SUCCESSFUL in 41s**, 76 tarefas executadas, incluindo compilação javac dos dois módulos. Log local: `motorista/build/429-gates-gradle.log`. XMLs finais contados separadamente na tabela abaixo. Passaram os novos casos 429 HTML/vazio/null/JSON inválido, rotação 429 sem bearer e com cooldown no relogin, 404/5xx com corpo não confiável sem autorização/desativação inferida ou resposta remota exibida, e 200 inválido ainda rejeitado. Regressões existentes 401 HTML, redirects 301/302/303/307/308 e resposta perdida na rotação passaram. Não há retry automático nem segunda conexão durante o cooldown.

Somente fontes/testes de `:motorista` e documentação de validação foram alterados. Google continua vazio/desabilitado (BuildConfig gerado conferido). Lint não foi repetido: dependências/analisador não mudaram; o diagnóstico Kotlin 2.4 versus 2.1 da rodada anterior e os gates de homologação abaixo continuam aplicáveis. Não houve GitHub, push, deploy, SSH, leitura de segredos ou uso de dados reais. Hermes reexecutará e revisará independentemente esta correção.

### Histórico anterior à correção de 429

Gradle wrapper real existente, AGP 8.9.3, sem alteração de wrapper/plugin global/coletor e sem supressão, baseline nova ou relaxamento de lint.

1. RED: `:motorista:testDebugUnitTest --tests '*HttpApiTest.unauthorizedWithoutJsonStillRevokesLocalAccess'` terminou com exit 1: esperado EXPIRED, recebido NETWORK. O corpo HTML de um 401 impedia descarte do bearer.
2. GREEN: a mesma seleção terminou com exit 0 após tratar 401 pelo status antes de interpretar JSON. O teste atravessa `AccessFlow` e `HttpApi` reais, com servidor `ServerSocket` local sintético.
3. `CredentialAttemptTest` foi escrito antes da nova fronteira: RED por classe ainda inexistente na compilação; GREEN após implementação e uso no provider real. Testa consumo único, resultado tardio após close e cancelamento. Não é execução do seletor Google Android em JVM.
4. `:motorista:testDebugUnitTest :app:testDebugUnitTest --rerun-tasks --console=plain`: **BUILD SUCCESSFUL**, 42 tarefas executadas, exit 0. Ambas as suítes foram efetivamente reexecutadas, sem resultado FROM-CACHE/UP-TO-DATE nessa rodada.
5. Rodada final após ajuste de formatação: `:motorista:testDebugUnitTest :app:testDebugUnitTest :motorista:assembleDebug :app:assembleDebug :motorista:lintDebug :app:lintDebug --console=plain`: **BUILD SUCCESSFUL**, exit 0, 96 tarefas (15 executadas, 81 atualizadas). O APK Motorista foi regenerado; tarefas do coletor sem mudanças permaneceram atualizadas. `:motorista:signingReport` também passou na rodada anterior, sem ler chave privada.

Logs locais de execução em `%TEMP%/motorista-final-gradle.log`, `%TEMP%/motorista-rerun-tests.log` e `%TEMP%/motorista-delivery-gradle.log`; não são conteúdo necessário do Git. Relatórios Gradle estão nas pastas `build/reports` de cada módulo.

## Contagens separadas dos XMLs

Lidos `motorista/build/test-results/testDebugUnitTest/TEST-*.xml` e, separadamente, `app/build/test-results/testDebugUnitTest/TEST-*.xml`. Soma dos atributos `tests`, `failures`, `errors`, `skipped` dos elementos `testsuite`.

| Módulo | Suítes | Testes | Falhas | Erros | Skips |
| --- | ---: | ---: | ---: | ---: | ---: |
| `:motorista` | 4 | **32** | 0 | 0 | 0 |
| `:app` | 15 | **82** | 0 | 0 | 0 |

Detalhe Motorista após a correção de 429: AccessFlowTest 12; CredentialAttemptTest 3; EncryptedStoreTest 2; HttpApiTest 15. A contagem anterior de 92 misturava módulos e não representa testes exclusivos do Motorista. A rodada final tem 114 testes somando módulos, sem atribuí-los todos ao novo módulo.

Cobertura exercitada: UUID/segredo independentes, login sem configuração bloqueado, nonce recebido e token Google integral na fronteira, pendência e troca de instalação, duplicidade bloqueada, cancelamento/fechamento antes do POST, expiração/revogação, logout offline sem alegar revogação remota, rotação sem extensão absoluta/reuso de bearer, descarte antes da rotação, perda de resposta de rotate com conexão real fechada e ausência de segunda conexão, shapes HTTP, corpos `{}` e bearer, restrição de host/endpoint, redirects 301/302/303/307/308 sem encaminhar credencial, 404/429/Retry-After, AES/GCM após reabertura/saída, chave diferente e adulteração rejeitadas.

## Revisão e contrato

Conferidos os requests/returns no SHA backend `1d6ffd03896d94ea23e9854c043c6a7de485490c` por `git show`: `MotoristaAcessoService.challenge/login/session`, DTOs `Me/LoginResult` e `meDto` no repositório SQL. Isto verificou que datas ficam dentro de `session`, token chama-se `token` com `tokenType:'Bearer'`, nome fica em `motorista.nome`, ID do motorista é string e rotate não exige `status:'autorizado'`. A fixture antiga com ID numérico foi corrigida para UUID string. Não foram executados banco, servidor ou OAuth real; os testes locais não validam a assinatura Google.

Correção funcional encontrada na retomada: 401 com corpo inválido agora invalida acesso local independentemente do JSON. Endurecimento de lifecycle: referência fraca à Activity, contexto de aplicação para o manager, callback estático, remoção de callbacks pendentes e tentativa de credencial com campo descartado após consumo/cancelamento. O Future da tentativa anterior guardava o ID token como resultado enquanto um callback pudesse retê-lo; o novo sinal de conclusão é `Void`. Não há token em estado salvo/log ou novo retry após rotate. UI e chamada Google usam main executor; disco/rede/espera usam worker. Esta revisão de fonte e os testes de domínio não substituem a observação de referências, render e ANR em aparelho.

## Lint e compatibilidade Kotlin

`lintDebug` terminou com exit 0 nos dois módulos. Relatório Motorista: **0 errors, 5 warnings** (CredentialManagerMisuse por não distinguir NoCredentialException, ícone ausente e três SetTextI18n). O callback trata todas as GetCredentialException como cancelamento/indisponibilidade, sem retry automático; UX diferenciada de ausência de credencial segue como refinamento. Relatório coletor: **0 errors, 51 warnings**, sem alterar suas fontes/configuração.

Além desses relatórios, o console de `:motorista:lintAnalyzeDebug` e das análises de testes registrou:

```text
googleid-1.2.1 ... kotlin_module
Module was compiled with an incompatible version of Kotlin.
The binary version of its metadata is 2.4.0, expected version is 2.1.0.
```

O diagnóstico é real, originado do analisador Kotlin usado pelo lint na leitura dos metadados da dependência Google. O projeto deste módulo é Java: `javac`, resolução AAR, D8/dex, empacotamento e testes JVM passaram contra a biblioteca real; não foi necessário compilar fonte Kotlin do aplicativo. O diagnóstico não fez o Gradle falhar nesta combinação, mas limita a confiança da análise de símbolos/metadados Kotlin dessa dependência. Não se conclui análise estática integral nem compatibilidade do seletor em runtime pelo exit 0. Não foram usados `abortOnError=false`, `checkReleaseBuilds=false`, `-x lint`, skip de verificação de metadados, troca global de Kotlin/AGP ou downgrade improvisado. Reavaliar a compatibilidade do analisador em frente própria e homologar Google em aparelho antes de piloto.

## Artefatos locais finais

APKs debug locais, sem publicação e sem binários adicionados ao Git. Raiz dos caminhos: `C:/ambdes/Projetos/bina/.wt-motorista-android/`.

| APK | Bytes | SHA-256 |
| --- | ---: | --- |
| `motorista/build/outputs/apk/debug/motorista-debug.apk` | 4678091 | `C91D17C3193410B3B93B26B64887A5388279C8AFBA9141B2EBD3236CCA15AA1A` |
| `app/build/outputs/apk/debug/app-debug.apk` | 7531591 | `E09D79AACD9EBC07930C9E86D538BB2556D2DFE28E53A3A3C30653A81A99F80C` |

Certificado debug Motorista, SHA-1 público do signingReport: `07:DF:D9:87:33:DD:57:D4:53:52:D3:DF:DF:45:D7:F1:FA:BA:B9:7A`. Pacote `br.com.bomgas.bina.motorista.dev`, versão `0.1.0-dev` (1). BuildConfig gerado continua com Web Client ID vazio. Não foi lido debug keystore ou material de assinatura real.

Manifest mesclado inspecionado: pacote/versão próprios, `allowBackup=false`, regras de extração e `usesCleartextTraffic=false`. Permissões finais: INTERNET, USE_BIOMETRIC, USE_FINGERPRINT e a permissão interna AndroidX DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION. As três últimas vêm das dependências; nenhuma permissão de telefonia ou localização foi adicionada. Não foi alterado o manifest do coletor.

## Limitações e gates

- Sem IDs OAuth reais: login desabilitado. Sem provisionamento Google, audience/azp/nonce reais conferidos ou feature ativada no servidor.
- Sem aparelho/emulador confirmado disponível; `adb` não foi encontrado no PATH. Não houve instalação, captura, testes instrumentados ou inspeção real de backup/transferência/lifecycle. Não se declara renderização testada, autenticação homologada ou pronto para piloto.
- Transporte sintético usa HTTP loopback da JVM e não comprova TLS/redirect/retry da implementação Android em aparelho. O endpoint de execução continua HTTPS fixo e redirects são desativados explicitamente; repetir cenários de rede em homologação Android.
- Criptografia JVM foi testada com chave AES sintética; Android Keystore, AtomicFile e comportamento de fabricantes exigem aparelho. Não se alega atestação física/hardware nem zeroização de Strings.
- Revisão independente/testes de Hermes e roteiro de homologação do documento técnico permanecem gates de integração/aceite. Nenhum push, deploy, SSH, publicação ou alteração do servidor foi realizado.

`git diff --check` executado sem erros; o commit inclui somente fontes, configurações, testes e documentação desta fatia. O SHA é informado na entrega ao mantenedor, evitando autorreferência impossível no documento versionado.
