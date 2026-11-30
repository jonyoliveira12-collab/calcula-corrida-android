# JHONDRIVER 0.9.8 — carro, moto e conferência das leituras

- Seleção persistente de Carro/Moto no início, nas configurações e no semáforo.
- Metas, custos e faixas numéricas independentes. A primeira troca herda valores atuais; conferir os próprios custos, sem estimativas de moto inventadas. A atualização mantém o perfil atual e todas as opções existentes.
- As ofertas novas guardam o veículo selecionado; o início mostra o perfil ativo, o histórico completo é preservado. Registros anteriores sem veículo permanecem na visualização original de carro (perfil padrão), sem alterar dados históricos.
- Trocar perfil remove etiquetas antigas e aguarda uma nova leitura.
- Correção: duas linhas de trecho com separador •/· agora são somadas como embarque + viagem, em vez de tratar o primeiro trecho como total. Aplicável a Uber, 99, inDrive e iFood. Totais conflitantes ou mais de dois trechos não produzem resultados presumidos.
- Cálculos protegem contra overflow, limites inválidos e resultados não finitos. Ajustes de faixas mantêm a ordem vermelha/verde; nota limitada a 5.
- Fórmulas: R$/km = valor / (embarque + viagem); R$/hora = valor × 60 / minutos totais. Tipo de veículo altera custos e limites configurados, nunca os números exibidos na oferta.
- Sem alterações no PX ou na câmera.

## Verificação

Testes JVM para quatro plataformas, metros/quilômetros, total e trechos, totais ambíguos, limites e overflow, regressão do exemplo Uber de R$19,09/7km/10min. Teste nativo para alternância, persistência após reabertura, independência de valores e veículo no histórico, mais regressões de câmera/PX/dashboard. Validação em aparelho físico e com as ofertas novas do usuário ainda necessária; não há garantia de OCR perfeito em todos os layouts.
