# Tratamento de erros

A API agora devolve JSON com `status`, `code`, `message` e `fieldErrors` para falhas tratadas. Detalhes de SQL e exceções ficam somente nos logs do servidor.

- 400: dados ou parâmetros inválidos.
- 401/403: autenticação ou permissão.
- 404: registro não encontrado.
- 409: registro duplicado, vínculos ou conflito de atualização.
- 413: arquivo acima do limite.
- 503: falha de acesso ao banco.
- 500: erro interno com mensagem segura.

O front exibe uma notificação centralizada, mantém a recuperação dos botões de envio e evita repetir a mesma mensagem em menos de cinco segundos. Mantém os dados digitados para uma nova tentativa. Não repete automaticamente operações de gravação.

Este tratamento comunica falhas durante requisições; não corrige a configuração ou a estrutura do banco. Se a API não conseguir iniciar, o front informa falha de conexão.

Validação: build Angular e oito verificações das mensagens passaram. Os testes Java adicionados precisam ser executados com Java 21 e Maven: `./mvnw -Dtest=ApiExceptionHandlerTests test`.
