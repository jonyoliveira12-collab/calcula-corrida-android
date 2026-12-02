# Ajustes JD 0.9.6

- Suporte: botão direto para WhatsApp no painel de ajustes e na ajuda. Tenta WhatsApp pessoal e Business, com link web como alternativa. Abre a conversa com texto editável; não envia mensagens automaticamente.
- Câmera: a opção “parar e salvar” na bolinha JD encerra o serviço e salva no aparelho sem abrir a atividade. A intenção de parar é preservada mesmo se a gravação terminar enquanto o menu estiver aberto.
- PX: aba Amigos com busca, código próprio para copiar, convite por código, aceite/recusa, cancelamento e abertura de conversa privada com amigos aceitos. Continua usando a conta autenticada e as funções existentes; não altera permissões ou dados de outras pessoas. Atualizar canais e amigos recarrega a lista.
- Padrões de instalação: metas R$1,65/km e R$45/h; custo estimado R$1,50/km; nota e tempo visíveis; lucro estimado e voz desativados. Semáforo: limites R$1,10/1,54 por km, R$30/44 por hora e notas4,60/4,65. Mínimos de valor/lucro0. Os nomes das faixas seguem as fotos fornecidas.
- Metas e semáforo agora usam preferências independentes. Em instalações existentes, a migração não sobrescreve valores personalizados e conserva os limites que estavam salvos nas chaves compartilhadas.

Validação: testes JVM de padrões/migração, teste de dispositivo dos dois painéis e da independência das metas, fluxo de convite/aceite/busca/canal PX com servidor simulado, regressões do rádio, parada real da câmera em segundo plano sem abrir atividade e revisão das capturas em celular/tablet. Não usa contas reais para enviar convites durante os testes.
