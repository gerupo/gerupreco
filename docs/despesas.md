# Divisão de despesas

O módulo Android permite criar grupos com pessoas que já entraram com Google, abrir um jantar por consumo e acompanhar marcações até o fechamento. Cada UID identifica uma pessoa. O vínculo entre aparelho e UID fica em `despesaAparelhos`. O rastreamento continua usando a coleção `device`.

## Configuração antes de disponibilizar ao grupo

- No Firebase Authentication do projeto Android, habilitar Google e cadastrar as impressões SHA das assinaturas Android usadas para teste e distribuição. Usar o google-services.json correspondente, com cliente OAuth Web.
- Integrar os blocos de [firestore.despesas.rules](../firestore.despesas.rules) às regras ativas. Esse arquivo cobre apenas o módulo de despesas. Preservar as permissões legadas por coleção e restringir ao escopo original qualquer permissão pública genérica que também alcance as novas coleções. Publicar o conjunto integrado antes de distribuir a versão.
- Verificar com contas distintas a leitura da lista do grupo, o acesso dos participantes ao cupom transcrito e o bloqueio dos detalhes para um membro do grupo fora do jantar.
- O reconhecimento de texto latino roda no celular. O app comprime a foto escolhida e a envia para o Cloud Storage ao salvar. O Firestore guarda o caminho do anexo. Depois que a despesa é criada, somente participantes conseguem abrir a imagem vinculada. As regras ficam em `storage.despesas.rules`. Integre essas regras às do bucket ativo antes de publicar. O Cloud Storage do Firebase requer o plano Blaze.

## Gravação de despesas com validação no servidor

A criação usa a função autenticada `abrirDespesa` em `functions-despesas`, configurada em `firebase.gerusplit.json`. No ambiente de destino, publique a função antes de liberar a versão do Android e integre as regras de despesas no mesmo lançamento. As regras atualizadas bloqueiam a criação direta pelo APK antigo. A função valida a soma dos pagadores e grava o lançamento, o resumo, o histórico e o aviso em uma transação. Os novos lançamentos guardam a escala monetária explicitamente. Os antigos continuam sendo lidos na escala 2, sem regravação de valores.

## Notificações do GeruSplit

O app registra um aviso junto de cada salvamento. O processo `functions/server.js` consulta a fila a cada 30 segundos e envia pelo FCM aos aparelhos vinculados aos participantes e pagadores, excluindo a conta que fez a ação. Para ativar, publicar as regras integradas e atualizar o processo no servidor. O Android precisa de permissão para mostrar notificações. A mensagem usa o canal do GeruSplit, cita quem agiu e abre a despesa após autenticar e verificar o acesso.

## Quitação por lançamento

Depois do fechamento, quem deve pode simular e registrar a quitação. O servidor calcula quanto cada pagador tem a receber e reparte proporcionalmente, com distribuição determinística das menores unidades. Para outra moeda, o servidor consulta o Frankfurter, preserva a cotação exibida e aceita o valor efetivamente pago. Indisponibilidade ou moeda sem cotação permite valor manual com motivo registrado. A quitação registra pagamentos informados pelo usuário. A transferência de dinheiro é feita fora do app.

## Entregas seguintes

- Divisão por valores exatos na despesa simples. A divisão igual corresponde a uma parte por pessoa.
- Consolidar saldos entre lançamentos por moeda, calcular compensações rastreáveis, registrar quitações consolidadas e pedidos de acesso ao detalhe de dívidas de terceiros.
