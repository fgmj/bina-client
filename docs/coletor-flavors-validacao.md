# Coletor 1.5.0 (21): flavors PROD/DEV (fgmj/bina-client#13)

Validação local em 2026-12-09, base `d16e461`, branch `release/coletor-flavors-20261209`.

## Contrato por flavor (dimensão `environment`)

| | `prod` | `dev` |
|---|---|---|
| Pacote | `br.com.bomgas.bina` | `br.com.bomgas.bina.dev` |
| Nome | Bina Coletor | Bina Coletor DEV |
| versionCode / versionName | 21 / `1.5.0` | 21 / `1.5.0-dev` |
| Servidor | `https://bina.bomgas.com.br` | `https://bina-dsv.bomgas.com.br` |
| Canal de atualização | `prod` | `dev` |
| Provider | `br.com.bomgas.bina.updates` | `br.com.bomgas.bina.dev.updates` |
| Artefato | `app/build/outputs/apk/prod/release/app-prod-release-unsigned.apk` | `app/build/outputs/apk/dev/debug/app-dev-debug.apk` |

**O build Gradle PROD é intencionalmente sem assinatura; não publique esse arquivo.**
O artefato final é assinado externamente com chave PROD estável fora do Git.
O DEV usa a chave debug local existente, preservada em diretório de assinatura com
ACL restrita fora do Git: `C:/Users/ferna/AppData/Local/hermes/signing/bina-coletor/bina-coletor-dev-debug.keystore`.
Ao compilar em outro host ou após reinstalar a ferramenta, restaure esse keystore
como `~/.android/debug.keystore` ANTES do build; nunca deixe o Gradle criar outra
chave para o canal DEV. Certificado DEV SHA-256 esperado:
`a25dc5ac744845d0c7996a87c6f302b4556dae848e9a2d08cecb3a7db02da979`.
Certificado PROD SHA-256 esperado:
`27f3f680ea6df850082284b4dc9fbb179a318de1b31de7913811c72b06256ff8`.

## Verificação independente dos artefatos finais

- Execução Gradle independente com `--rerun-tasks`: 145 tarefas executadas, BUILD SUCCESSFUL.
- JVM: PROD release 92/92, DEV debug 92/92 e Motorista 32/32; zero falhas/erros/skips.
- Lint PROD release e DEV debug: zero erros; 46 avisos em cada variante (não comparados à base).
- AAPT2 nos dois APKs: pacote, versionCode 21, versionName, debug flag, provider e cleartext=false conferidos.
- DEX de cada APK contém apenas seu destino fixo; não contém a URL do outro ambiente.
- Assinaturas verificadas por apksigner; PROD release não-debug, v2/v3; DEV debug com chave preservada.
- Emulador isolado falhou nas duas inicializações (exit 139); nenhum aparelho conectado. Coexistência,
  telas/screenshots e testes instrumentados continuam pendentes; não são tratados como homologados.

## Decisões

- `EnvironmentConfig.active()` é a única factory pública. Lê `BuildConfig.SERVER_URL` e
  `UPDATE_CHANNEL` e remove barras finais, para não gerar `//api`.
- `EnvironmentConfig.local(...)` ficou restrita ao pacote, só como seam dos testes loopback.
  `fixed(...)` também é restrita ao pacote.
- `AppSettings.active()` não lê `local`, `localAddress` nem `localPort`. `select` foi removido.
- Configurações mostra ambiente, URL e versão somente leitura. Mantém nome do aparelho, teste de
  conexão, localização (opt-in, desligada por padrão), permissões e verificação de atualizações.
- Rascunho de configurações guarda só nome, base e revisão. A revisão de um rascunho de outro
  servidor continua sendo ignorada.
- Cleartext proibido no manifesto e em `network_security_config.xml`. A validação TLS não mudou.
- Verificações "Ambiente ativo alterado" que ficaram sempre verdadeiras foram removidas.
  `UpdateInstallActivity` ainda confere a chave persistida da oferta contra o endpoint do build.
- `CallReceiver.montaURL` (sem uso) foi removido.
- Payloads, identidade, timestamps, retries, dedupe, armazenamento e URL original dos registros
  enfileirados não mudaram. Nenhuma fila é esvaziada, migrada ou retargetada.

## TDD (RED -> GREEN)

Comando base: `./gradlew.bat <tarefa> --console=plain --no-configuration-cache`.

### Fatia A: identidade de build

RED (`:app:testDebugUnitTest --tests br.com.bomgas.bina.BuildContractTest`, antes dos flavors):

```
BuildContractTest > bothFlavorsShipCollectorRelease150 FAILED
    java.lang.AssertionError at BuildContractTest.java:13
2 tests completed, 1 failed
```

RED (`:app:testProdDebugUnitTest`):

```
Cannot locate tasks that match ':app:testProdDebugUnitTest' as task 'testProdDebugUnitTest' not found in project ':app'.
```

GREEN (`:app:testProdDebugUnitTest :app:testDevDebugUnitTest`): `BUILD SUCCESSFUL in 33s`.

### Fatia B: destino e canal fixos

Testes com URLs literais em `app/src/testProd` e `app/src/testDev`. RED de compilação:

```
EnvironmentConfigTest.java:20: error: cannot find symbol  (method fixed(String,String))
FlavorDestinationTest.java:8: error: cannot find symbol   (method active())
FlavorDestinationTest.java:17: error: cannot find symbol  (method active())
```

GREEN (`:app:testProdDebugUnitTest :app:testDevDebugUnitTest`): `BUILD SUCCESSFUL in 23s`.

### Fatia C: rótulo do aparelho por ambiente

RED: `DeviceLabelTest.java:8: error: incompatible types: String cannot be converted to boolean`
(linhas 8 a 10). GREEN: o teste passa nas execuções seguintes.

### Fatia D: sem override, tela somente leitura, sem cleartext

RED (`:app:testProdDebugUnitTest`):

```
FixedEnvironmentContractTest > theOnlyPublicDestinationFactoryIsTheBuildOne FAILED
FixedEnvironmentContractTest > applicationForbidsCleartextTraffic FAILED
FixedEnvironmentContractTest > settingsScreenShowsEnvironmentUrlAndVersionReadOnly FAILED
FixedEnvironmentContractTest > settingsStorageHasNoEnvironmentOverride FAILED
91 tests completed, 4 failed
```

Depois do RED, o teste de cleartext passou a conferir também o XML referenciado, que continuou no
manifesto com cleartext proibido. GREEN: comando completo abaixo.

### Preservação (caracterização, sem RED)

`queuedRecordsKeepTheirOriginalDestinationWhateverThisBuildTargets` usa servidor loopback real e a
fila reaberta do disco. Registra comportamento que já existia, por isso passou desde o início.

## Verificação final

```
./gradlew.bat :app:testProdDebugUnitTest :app:testDevDebugUnitTest :app:testProdReleaseUnitTest
  :app:assembleProdRelease :app:assembleDevDebug :app:lintProdRelease :app:lintDevDebug
  :motorista:testDebugUnitTest :motorista:assembleDebug :motorista:lintDebug
  --console=plain --no-configuration-cache
```

`BUILD SUCCESSFUL in 2m 13s`. Repetido com `:app:compileDevDebugAndroidTestJavaWithJavac` e
`--rerun-tasks`: `BUILD SUCCESSFUL in 1m 26s`, 177 tarefas executadas, sem erro de metadados Kotlin
na saída.

| Alvo | Testes | Lint |
|---|---|---|
| app prodDebug | 92, 0 falhas, 0 ignorados | não executado |
| app devDebug | 92, 0 falhas, 0 ignorados | 0 erros, 46 avisos |
| app prodRelease | 92, 0 falhas, 0 ignorados | 0 erros, 46 avisos |
| motorista debug | 32, 0 falhas, 0 ignorados | 0 erros, 5 avisos |

Os avisos incluem `SetTextI18n`, `GradleDependency`, `OldTargetApi`, `HardwareIds` e
`UnusedResources`. Não foram comparados com a base.

Pacote, versão, nome, provider e cleartext foram conferidos em `output-metadata.json`, manifestos
mesclados, recursos mesclados e `BuildConfig` gerado (prodRelease: `DEBUG = false`). `aapt2` não foi
executado: o comando foi negado pela permissão da ferramenta.

## Não validado

- Nenhum emulador ou aparelho. Os testes instrumentados foram atualizados e compilados (devDebug),
  mas **não executados**, inclusive o de preferências antigas `local/localAddress/localPort`.
- Sem verificação ao vivo dos servidores, dos canais de atualização, da instalação lado a lado ou
  da atualização assinada.

## Instalação limpa (escolha do mantenedor)

1. No app antigo, abrir o card **Envios** com rede e esperar "sem pendências". Conferir também a
   localização pendente. Desinstalar apaga as filas, e a instalação nova não as recupera.
2. Desinstalar o app antigo. A nova chave PROD não é compatível com a assinatura legada.
3. Instalar o APK assinado, conceder de novo as permissões (telefone, registro de chamadas,
   notificações, localização, instalação de apps desconhecidos), revisar a bateria e informar o nome.

Não há promessa de preservar dados após a desinstalação, nem de migração dos aparelhos concluída.

Pontos a observar:

- No Android 8+, o `ANDROID_ID` depende da chave de assinatura. Com chave nova, o aparelho pode
  aparecer no servidor como uma origem nova.
- O backup automático inclui as preferências. Uma restauração na instalação PROD pode trazer nome e
  `sourceId` antigos. O destino não é afetado, e as filas ficam fora do backup.
- Com PROD e DEV no mesmo telefone, **os dois** capturam as mesmas chamadas reais e enviam cada um
  ao seu servidor.
- Um registro antigo com destino `http://` (só possível sem instalação limpa) fica retido na fila,
  porque cleartext agora é proibido.
- Pontos de localização não guardam destino (comportamento anterior): vão para o servidor do build.

## Pendências para o orquestrador

- `ConfigSingleton.java` e `MDNSClient.java` não têm nenhuma referência e não alteram o destino.
  Não foram apagados porque `git rm` foi negado pela permissão.
