# Provas do ENEM, simulados e métricas reais

## O que o aluno faz

1. Em **Praticar → Provas**, envia o PDF do caderno de questões de **um dia** (Humanas = 1º dia, Exatas = 2º dia) e, de preferência, o **PDF do gabarito oficial do INEP do mesmo caderno** (ou cola o gabarito em texto).
2. A prova aparece na lista como "Lendo questões" e vira "Pronta" sozinha (a tela consulta o backend a cada 4 s).
3. Com a prova pronta:
   - **Simulado**: a prova inteira (tempo oficial) ou uma área só (3 min por questão). O tempo é medido no servidor, e a correção usa só o gabarito oficial.
   - **Quiz → "Questões reais do ENEM"**: questões com gabarito oficial da área da matéria escolhida.
4. Em **Progresso** aparecem as métricas reais: tempo médio por questão e por rodada no quiz, acerto e tendência, última nota da redação (com variação, média, melhor e média por competência) e o resultado dos simulados por área.

## Decisões

| Decisão | Motivo |
|---|---|
| Gabarito **só oficial** (PDF do INEP ou colado); a IA nunca resolve a questão | Se a IA errar, o app ensinaria errado com cara de oficial. Sem gabarito, a questão é guardada mas não vale ponto nem entra no quiz; qualquer aluno pode enviar o gabarito depois. |
| Extração por texto (PDFBox) primeiro; a IA só entra nas questões que o texto não resolve | Funciona sem chave de IA e com custo baixo. Nenhuma questão some: no pior caso ela entra com o texto bruto e o aluno responde pela imagem da página. |
| Imagem da página original (`GET /api/provas/{id}/paginas/{n}`) | O texto do PDF perde gráficos, figuras e tabelas, que são o centro de muitas questões do ENEM. |
| Processamento em segundo plano (`@Async` depois do commit) | Um caderno inteiro com ajuda da IA passa do tempo limite do nginx (180 s). Se o backend reiniciar no meio, a prova é retomada ao subir. |
| Tempo do simulado medido no servidor | Recarregar a página, trocar de aparelho ou mexer no relógio não muda o tempo registrado. |
| Acerto bruto, **sem nota TRI** | A TRI depende de parâmetros por questão que o INEP não publica junto com a prova. |
| Qualquer aluno logado envia; 5 provas a cada 24 h por pessoa; mesmo PDF (SHA-256) não entra duas vezes | Banco de provas compartilhado, com o custo de IA limitado. |
| Só quem enviou pode excluir, e só se a prova nunca foi usada em simulado | Excluir apagaria o histórico de outros alunos. |

## Formato da prova

`EstruturaEnem` sabe a numeração por ano:

- **A partir de 2017**: 1º dia = Linguagens (1–45, sendo 1–5 Inglês **ou** Espanhol) + Humanas (46–90), 5h30; 2º dia = Natureza (91–135) + Matemática (136–180), 5h.
- **Até 2016**: 1º dia = Humanas (1–45) + Natureza (46–90), 4h30; 2º dia = Linguagens (91–135, 91–95 língua estrangeira) + Matemática (136–180), 5h30.

## Endpoints novos

| Método | Caminho | O que faz |
|---|---|---|
| POST | `/api/provas` (multipart: `arquivo`, `gabarito`?, `gabaritoTexto`?, `ano`, `dia`, `caderno`?, `fonte`?) | Envia a prova; responde na hora com `status: PROCESSANDO`. |
| GET | `/api/provas`, `/api/provas/{id}` | Lista e acompanha o processamento. |
| POST | `/api/provas/{id}/gabarito` (multipart) | Gabarito enviado depois (se a prova ainda não tem). |
| GET | `/api/provas/{id}/paginas/{n}` | Página original em PNG. |
| DELETE | `/api/provas/{id}` | Exclui (só quem enviou, sem simulados). |
| GET | `/api/provas/questoes/quiz?area=&materia=&quantidade=` | Questões reais para o Quiz. |
| POST | `/api/simulados` `{provaId, escopo, lingua}` | Começa um simulado (abandona o que estiver aberto). |
| GET | `/api/simulados/em-andamento` | Simulado aberto (204 se não houver). |
| GET | `/api/simulados/{id}` · `/api/simulados/{id}/resultado` · `/api/simulados/historico` | Retomar, ver correção e histórico. |
| POST | `/api/simulados/{id}/entregar` `{respostas: {questaoId: "A"}}` · `/api/simulados/{id}/abandonar` | Entregar (corrige no servidor) ou desistir. |
| GET | `/api/progresso/metricas` | Métricas reais da tela de Progresso. |

## Banco

`db/11_provas_enem.sql` cria `tb_provas`, `tb_prova_arquivos` (o PDF, em tabela separada), `tb_prova_questoes`, `tb_simulados` e `tb_simulado_questoes`. Como os scripts de `db/` só rodam com o banco **vazio**, num ambiente que já existe rode o script à mão (`psql -f db/11_provas_enem.sql`) ou apague o volume `askia_db_data`.

## Limites de upload

PDF da prova até 40 MB e PDF do gabarito até 5 MB (`application.properties`); o nginx aceita até 50 MB em `/api/` (`client_max_body_size`). PDF escaneado (só imagem, sem texto) não é lido: o app avisa e a prova fica com status de erro.
