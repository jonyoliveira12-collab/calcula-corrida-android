# Câmera com áudio opcional — 0.9.13

A tela da câmera permite ativar “Gravar áudio do ambiente”. A opção vem desativada e é salva para a próxima sessão, inclusive quando iniciada pela bolinha JD. Para áudio, a interface solicita RECORD_AUDIO; sem autorização, a gravação com áudio não começa. Vídeos antigos e o modo sem áudio continuam disponíveis.

A gravação usa H.264 e, quando solicitado, uma faixa AAC mono de 44,1 kHz/96 kbps. Os segmentos continuam automaticamente com o mesmo modo, inclusive com a tela desligada. O aviso persistente mostra “com áudio” ou “sem áudio”, e o Android mantém seus indicadores. Os arquivos ficam privados neste aparelho.

PX e câmera com áudio têm exclusão mútua. Se o PX estiver ativo, o usuário precisa sair do canal ou escolher vídeo sem áudio. Se a câmera estiver usando o microfone, entrar ou transmitir no PX é bloqueado com explicação. Nenhum canal é desconectado automaticamente. O modo sem áudio pode ser usado com PX.

Uma interrupção do microfone sinalizada pelo Android encerra a sessão e preserva os arquivos válidos, em vez de continuar indicando captura de áudio. A interação com chamadas e outros gravadores depende também das regras do Android; testes em emulador não comprovam o som ambiente de cada microfone físico.

Validação prevista: testes nativos verificam duas faixas reais no MP4, amostras AAC e de vídeo nos segmentos gravados com tela desligada, início pelo JD, parada pelo JD, notificação clara e bloqueio do PX nas duas direções. Os testes existentes mantêm a verificação de vídeos sem áudio e das demais funções.
