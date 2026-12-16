# JD 0.9.7

A bolinha JD oferece “Iniciar gravação pela JD” e “Parar e salvar”. O início usa uma pequena janela de preparação que inicia automaticamente e retorna ao aplicativo anterior; não exige abrir a tela completa da câmera. Se ainda faltarem permissões de câmera/notificações, o Android pede autorização. Essa janela visível é necessária para atender às regras atuais de permissão de câmera em uso. Cancelar antes da confirmação interrompe a preparação.

A gravação usa serviço de câmera com notificação e mantém um bloqueio parcial de CPU, limitado e liberado ao finalizar, para continuar com a tela desligada. Não acende nem desbloqueia a tela. Continuam valendo os limites de15min/500MB, as permissões e os controles de privacidade do Android. Sem áudio, reinício automático ou envio de vídeo para servidor.

Os filtros recuperam as cores de Uber (preto/branco),99 (amarelo),inDrive (verde) e iFood (vermelho), mantendo indicação de seleção e os filtros funcionais.

Verificação: início pela JD sem abrir controles completos, parada pela JD sem abrir atividade, vídeo com quadros reais durante o período de tela apagada, notificação ativa, ausência de faixa de áudio e regressões do painel/PX/configurações.
