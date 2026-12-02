# JHONDRIVER 0.9.9 — volume, mensagens PX e recuperação da conexão

- Volume próprio do PX de 0 a 100%, persistente, aplicado à recepção ao vivo, mensagens e efeitos. Não modifica o volume global do Android.
- Rádio ao vivo preservado. Novo modo de histórico por canal: grava apenas durante o gesto explícito, envia ao finalizar e permite recuperar mensagens recebidas enquanto o destinatário estava offline. Arquivos AAC de até 60 segundos, limite de 1 MiB e retenção de 7 dias. Não recupera áudio antigo que nunca foi gravado.
- Configurar histórico: ambos os participantes de uma conversa privada ou o responsável pelo grupo podem ativar/desativar. Todos devem atualizar o aplicativo para conversar nesse modo; clientes antigos recebem orientação para atualizar. A ativação é explícita e a tela informa a retenção.
- “Áudios salvos” abre mensagens sem entrar no canal ou ligar o microfone. Indicador de novas mensagens é atualizado ao abrir o PX. Não há promessa de notificação instantânea com o aparelho sem internet ou aplicativo encerrado.
- Saída pendente fica em arquivos privados da conta, sem credenciais, para nova tentativa enquanto o canal estiver ativo. Não apresenta confirmação de envio antes do servidor aceitar.
- Falha temporária de keepalive libera a captura sem derrubar imediatamente o canal; perda do transporte tenta reconectar ao mesmo canal, com recuo e sem reabrir o microfone. Revogação de acesso/sessão continua encerrando o PX.
- Áudios e arquivos ficam em bucket privado; acesso mediado pela Edge Function com Auth, sessão e participação atual no canal. Sem URLs públicas. Validação de AAC/duração no servidor e integridade SHA-256 no cliente. Limpeza de vencidos pelo cron existente.

## Verificação

SQL transacional com contas sintéticas: ordem de reserva/publicação, idempotência, acesso de estranhos, caixa de entrada, sessão revogada, prazo e exclusão. Requisições anônimas rejeitadas. Validador MP4 executado com casos malformados e um arquivo AAC real compatível com Android. Testes nativos incluem captura real/extração AAC, envio simulado, histórico com rádio desligado, persistência do volume, falha temporária e reconexão sem captura automática. Testes com backend simulado não substituem validação entre aparelhos físicos; integração autenticada da Edge Function é conferida separadamente.

Integração HTTP autenticada concluída com três contas sintéticas e um AAC real: envio/duplicata, destinatário sem conexão de rádio, caixa de entrada, conteúdo baixado idêntico, estranho recusado e transporte de histórico. As contas/arquivos de teste foram removidos, e a função temporária de QA foi desativada. Nenhum dado ou conversa de usuários reais foi utilizado.
