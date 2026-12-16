# Estabilidade das leituras — 0.9.12

Texto acessível e OCR passam pela mesma confirmação por aplicativo. Duas observações independentes, separadas por pelo menos 180 ms, devem concordar antes de publicar um novo valor. Repetir o mesmo snapshot ou girar a mesma imagem não conta como nova confirmação. Na prática, o texto costuma confirmar no próximo ciclo de leitura; OCR depende de uma segunda captura.

Callbacks de imagens anteriores à última leitura completa são descartados. Texto completo recente tem preferência sobre OCR por 1,5 segundo; quando o texto fica incompleto, duas novas imagens podem assumir a leitura. Trocar a janela ou a origem reinicia a confirmação. Após localizar uma oferta por imagem, a próxima captura prioriza esse aplicativo e essa janela para confirmar os mesmos dados; a busca por outras janelas volta quando a oferta desaparece. Oscilações isoladas não substituem valores já confirmados. Um novo preço sem percurso completo precisa de duas observações independentes para retirar o cartão anterior; nunca é usado para calcular um percurso incompleto.

A identidade financeira usa valor, distância TOTAL e duração TOTAL. Variações em endereços ou distribuição dos trechos não duplicam cálculos quando os totais concordam. Uma nota do passageiro identificada depois precisa de confirmação para atualizar o semáforo, sem gravar outra oferta ou repetir o anúncio financeiro. Ofertas encerradas, pausa e troca de perfil limpam a confirmação.

As fórmulas e os limites de ganho permanecem os mesmos. Não se introduz teto artificial de ganho. A confirmação reduz oscilações; não prova a correção de uma leitura errada que se repete de forma consistente. Casos reais ainda precisam ser conferidos com a oferta original.

## Verificação

Testes unitários cobrem os quatro aplicativos, snapshots repetidos, OCR antigo, prioridade de texto, OCR exclusivo, janelas independentes, mudanças reais, metadados e limpeza de estado. A suíte existente cobre interpretação e cálculos. As regressões Android verificam interface, PX e câmera. Resultados definitivos ficam no relatório da versão publicada.

A confirmação de imagem considera o custo real de captura e reconhecimento: imagem com mais de 6 segundos é recusada; o intervalo máximo entre duas capturas concordantes é de 7 segundos. Texto mantém limite de 2,5 segundos. Leituras anteriores à última observação completa continuam bloqueadas, mesmo dentro desse intervalo. Cartões pequenos são ampliados antes de reconhecer os caracteres, sem reconstruir números por suposição.

A captura alternativa identifica as próprias etiquetas pelo identificador real da janela antes de ocultá-las; isso evita recortar o preço por diferenças entre a área da janela e a área do conteúdo. Janelas de outros aplicativos continuam excluídas. Um recorte parcial não serve para concluir que a oferta desapareceu.
