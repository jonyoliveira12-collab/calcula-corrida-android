# JHONDRIVER 0.9.11

Correção da leitura de duração com horas: “1 h 20 min” passa a contar 80 minutos, incluindo também o tempo de chegada ao passageiro quando informado. Suporte a horas inteiras, horas decimais e formato compacto como “1h20min”. Os formatos são convertidos antes da leitura dos trechos e da conferência do resumo, nas ofertas Uber, 99, inDrive e iFood. Durações incompletas ou conflitantes não geram classificação.

O ganho por hora continua sendo uma projeção bruta da oferta: valor / minutos totais × 60. Não é faturamento já recebido, nem lucro líquido. Nenhum teto artificial é aplicado a ofertas válidas.

Estabilidade da câmera: aguarda o encerramento da sessão anterior antes de configurar o próximo arquivo, evitando uma corrida de callbacks no Camera2 antigo. Teste cobre várias trocas com a tela apagada.
