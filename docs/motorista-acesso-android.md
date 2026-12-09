# Bina Motorista DEV — acesso Android

Primeira fatia de bina-client#12, vinculada ao épico server#26. Implementação local em `feat/motorista-acesso-android`, base `270af38718a448cf36393379485455612f034cd5`. Não habilita piloto nem conclui homologação Google. O coletor `:app`, wrapper, AGP e versões globais permanecem intactos.

## Aplicativo e configuração

- Módulo `:motorista`, pacote instalável `br.com.bomgas.bina.motorista.dev`, namespace `br.com.bomgas.bina.motorista`.
- Versão própria `versionCode=1`, `versionName=0.1.0-dev`; minSdk 26, compileSdk/targetSdk 35, Java 17, AGP existente 8.9.3.
- Somente permissão INTERNET declarada diretamente pelo módulo; o manifest mesclado acrescenta USE_BIOMETRIC, USE_FINGERPRINT e a permissão interna DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION pelas dependências AndroidX. Sem telefonia, GPS, coleta, pedidos, vendas ou sincronização financeira.
- Endpoint fixo: `https://bina-dsv.bomgas.com.br/api/motorista/v1`. Não há seletor público de endpoint. O construtor de teste, com visibilidade de pacote, aceita somente HTTP em `127.0.0.1` e o caminho exato, sem usuário/query/fragmento; não é usado pela Activity.
- Dependências: `androidx.credentials:credentials:1.6.0`, `credentials-play-services-auth:1.6.0`, `googleid:1.2.1`, Gson 2.13.1. AARs credentials exigem minCompileSdk 35/minAGP 8.6.0, atendidos neste projeto.

O Web Client ID é lido de `motoristaGoogleWebClientId` (propriedade Gradle, precedência) ou `MOTORISTA_GOOGLE_WEB_CLIENT_ID` (ambiente do processo de build). Configure somente em ambiente/local não versionado, por exemplo no arquivo pessoal de propriedades Gradle. Seu conteúdo entra no `BuildConfig` do APK e não é segredo OAuth. Nunca incluir client secret. Nenhum ID real foi fornecido: valor padrão vazio, botão Google desabilitado e mensagem de configuração pendente. A build entregue permanece assim.

Certificado **debug** realmente usado, obtido com `:motorista:signingReport` em 09/12/2026: SHA-1 público `07:DF:D9:87:33:DD:57:D4:53:52:D3:DF:DF:45:D7:F1:FA:BA:B9:7A`. Não foi lida a chave. Provisionar um cliente OAuth do tipo Android com esse pacote/SHA-1 no projeto DEV e um Web Client ID explícito para a audience. Certificado release e seus IDs ainda não foram provisionados nesta entrega. Não inferir IDs do coletor ou do login web.

## Contrato conferido no backend fonte

Fonte fixada: bina-cloud-server `1d6ffd03896d94ea23e9854c043c6a7de485490c`, `docs/motorista-acesso-backend.md`, `src/services/motoristaAcessoService.ts`, `src/services/motoristaAcessoTypes.ts` e `src/repositories/motoristaAcessoRepository.ts` (`meDto`). Conferidos também por `git show` do SHA fixado, sem alterar o servidor. Os JSONs sintéticos dos testes seguem esses retornos; não constituem teste de integração com o servidor DEV.

| Operação relativa ao prefixo | Requisição | Resposta consumida |
| --- | --- | --- |
| POST `/auth/challenges` | `{installationId,installationSecret}` | 201 `{challengeId,nonce,expiresAt}` |
| POST `/auth/google` | `{challengeId,idToken,installationId,installationSecret}` | 202 `{status:'pendente',solicitacaoId,expiresAt}` |
| Mesmo login, troca de instalação | Mesmo corpo | 409 `{code:'INSTALLATION_APPROVAL_REQUIRED',message,requestId,status:'pendente',solicitacaoId,expiresAt}` |
| Mesmo login, autorizado | Mesmo corpo | 200 `{status:'autorizado',token,tokenType:'Bearer',motorista:{id,nome},session:{expiresAt,absoluteExpiresAt}}` |
| GET `/me` | Bearer, sem corpo/query | 200 `{motorista:{id,nome},session:{expiresAt,absoluteExpiresAt}}` |
| POST `/auth/rotate` | Bearer e `{}` | 200 `{token,tokenType:'Bearer',motorista:{id,nome},session:{expiresAt,absoluteExpiresAt}}` |
| POST `/auth/logout` | Bearer e `{}` | 204 sem corpo |

`motorista.id` é string no DTO fonte; o cliente só exibe o nome recebido, não oferece seleção de motorista. Datas são ISO UTC. Challenge ID, nonce, segredo de instalação e bearer são base64url sem padding, 43 caracteres. A instalação gera UUID v4 e segredo CSPRNG de 32 bytes independentes. Não há autenticação por e-mail/telefone/GPS nem sessão via cookie web.

O provider usa `CredentialManager.create(applicationContext)`, `GetGoogleIdOption`, `setServerClientId` explícito e `setNonce` com o valor **exato recebido do challenge**. A chamada real Java é `getCredentialAsync(Activity, request, CancellationSignal, Executor, callback)`, com extração `GoogleIdTokenCredential.createFrom(...).getIdToken()`. Envia o token integral no corpo HTTPS; não extrai claims para substituir prova. Validação de assinatura, audience, nonce e `azp` pertence ao backend. Não usa GoogleSignIn legado nem WebView. As assinaturas foram compiladas contra os AARs reais.

## Estado, ciclo de vida e proteção

`AccessFlow` separa domínio dos adaptadores Google, HTTP e armazenamento. `MainActivity` apresenta PT-BR: configuração, login, pendente, instalação aguardando administrador, autorizado com nome, saída e erros. Aprovação requer novo challenge/login Google; não faz polling ou login repetido automaticamente. Botões e gate de domínio impedem operações simultâneas. O retorno à tela verifica `/me`; o prazo do bearer agenda nova verificação/expiração.

HTTP, espera da credencial e disco executam no executor de trabalho. UI e invocação/callback do Credential Manager usam o executor principal. `token()` recusa espera na main thread. Destruição cancela tarefa, sinal Google, conexão ativa e timers, fecha o domínio e impede gravação posterior. O provider mantém referência fraca à Activity e a limpa no fechamento; callback estático só mantém a tentativa transitória. `CredentialAttempt` descarta seu campo token ao consumir/cancelar e ignora resultados tardios, evitando token conservado dentro de um Future concluído retido pelo SDK. Strings Java não permitem garantir zeroização de heap; não se alega isso. O SDK pode manter referências próprias durante a operação, cuja liberação real precisa ser observada em aparelho.

O ID token, challenge e nonce não são persistidos nem inseridos em estado de tela. Não há logging de credenciais, payloads ou e-mail. Nome vem da sessão, sem e-mail. `FLAG_SECURE` bloqueia capturas da janela; `onStop` limpa o nome visível. Verificação de renderização, snapshots e lifecycle real permanece pendente.

`EncryptedStore` usa AES-256/GCM, IV aleatório de 12 bytes, tag de 128 bits e AAD específica do pacote/versão do envelope. `AndroidSecureStore` fornece chave não exportável do Android Keystore e arquivo privado com `AtomicFile`, em `noBackupFilesDir`. `allowBackup=false` e regras de backup/transferência excluem os dados. Corrupção, adulteração ou chave diferente falham fechadas, sem fallback em texto claro. Falha de armazenamento é exibida; não se promete saída bem-sucedida se a limpeza não pôde ser gravada. Recuperação operacional de dados/chave inutilizáveis exige limpar dados/reinstalar e nova aprovação se necessária. Isto não é atestação de aparelho físico nem garantia de hardware Keystore.

## Falhas e sessão

- 404 `ACCESS_DISABLED`: informa acesso desligado no DEV; não muda o flag do servidor.
- 401: remove a sessão local e exige login novo, inclusive se um intermediário devolver HTML/corpo inválido.
- 409 `INSTALLATION_APPROVAL_REQUIRED`: estado próprio de espera administrativa, sem bearer; demais 409 são conflito para revisão.
- 429: respeita `Retry-After` em segundos/data HTTP, com prazo mínimo e fallback seguro; bloqueia nova tentativa até o prazo. Sem retry automático.
- Rede/erro de parsing: não autoriza nem exibe resposta bruta. Não há retry cego de login/rotate.
- Expiração local/absoluta: descarta bearer; `/me` não pode estender o prazo absoluto nem substituir o token.
- Rotate: persiste o descarte do bearer **antes** de enviar a requisição. Rejeita reutilização de token ou extensão do limite absoluto. Resposta perdida/inválida ou falha de persistência exige login Google novo. Não tenta recuperar usando token antigo.
- Logout: limpa a sessão local antes da tentativa remota, preservando a identidade/segredo da instalação. Offline/falha remota informa explicitamente que a revogação remota não foi confirmada; não há fila de revogação. Administrador pode revogar sessões se necessário.
- Transporte: HTTPS DEV fixo, redirects 3xx recusados, limites de tempo e de tamanho, `no-store`, sem logs e sem credenciais na URL. Testes recusam redirecionamento para outro host, sem segunda conexão.

## Build e homologação pendente

```powershell
.\gradlew.bat :motorista:testDebugUnitTest :app:testDebugUnitTest --rerun-tasks
.\gradlew.bat :motorista:assembleDebug :app:assembleDebug :motorista:lintDebug :app:lintDebug
.\gradlew.bat :motorista:signingReport
```

APKs e contagens finais estão em [motorista-acesso-validacao.md](motorista-acesso-validacao.md). Sem publicação de APK, push, deploy ou modificação do servidor. Lint não foi enfraquecido. Há incompatibilidade real dos metadados Kotlin do googleid com o analisador atual, detalhada no relatório; sucesso do build não comprova OAuth ou análise estática integral dessa biblioteca.

Roteiro para o responsável após revisão independente de Hermes:

1. Provisionar clientes Android/Web DEV, consentimento e contas de teste; conferir pacote/certificado exatos. Configurar build local com Web Client ID explícito.
2. Conferir no servidor audience, lista Android `azp`, administradores e proxies efetivos. Manter `MOTORISTA_ACCESS_ENABLED=false` até autorização operacional e evidência da cadeia de rede conforme contrato backend. Não relaxar `azp` se o Google real não emitir o presenter previsto.
3. Em aparelho/emulador com Google Play compatível, instalar lado a lado com o coletor; conferir identidade visual, insets, ausência de permissões de coleta e login desabilitado na build sem configuração.
4. Homologar login real com challenge/nonce aceito, audience/nonce incorretos rejeitados e cancelamento do seletor sem POST de login. Nunca registrar tokens nem capturas com dados pessoais.
5. Validar conta pendente, aprovação administrativa, nova autenticação autorizada, nome correto, troca de instalação 409 e aprovação sem expulsar prematuramente a instalação anterior.
6. Validar `/me`, revogação, expiração, prazo absoluto, rotate e perda de resposta sem reenvio; logout offline limpa acesso e informa limite remoto. Exercitar 404/429 e volta da rede.
7. Rotacionar tela, colocar app em background, voltar e destruir durante seletor/rede; verificar cancelamento, ausência de callback na tela encerrada, ausência de ANR e referências/token liberados. Conferir armazenamento privado, backup/transferência e regressão do coletor.

Não foram feitos login Google real, inspeção de claims reais, instalação, captura, testes instrumentados ou teste contra DEV nesta execução. Nenhum aparelho/emulador foi confirmado disponível. Esses gates, revisão cruzada de Hermes e aceite humano continuam pendentes.
