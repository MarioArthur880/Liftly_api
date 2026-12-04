# Liftly API

Spring Boot 3 · Java 21 · PostgreSQL.

## Rodar

Variáveis de ambiente (exemplo com Neon, a URL precisa começar com `jdbc:postgresql://`):

```
DATABASE_URL=jdbc:postgresql://HOST.neon.tech/BANCO?sslmode=require
DATABASE_USERNAME=usuario
DATABASE_PASSWORD=senha
```

```
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
./mvnw test
```

Com `DDL_AUTO=update` (padrão) o Hibernate cria e atualiza as tabelas. Com `validate`/`none`, crie antes
`ALTER TABLE mensagem_grupo ADD COLUMN IF NOT EXISTS imagem TEXT;`.
Swagger em `/swagger-ui.html`.

## Chat em tempo real

WebSocket em `/ws/chat`, mensagens JSON. O token vai na primeira mensagem (não na URL).

| cliente → servidor | |
|---|---|
| `{"type":"auth","token":"..."}` | obrigatória primeiro |
| `{"type":"join","grupoId":"..."}` / `leave` | começa/para de receber o grupo |
| `{"type":"send","grupoId","texto","imagem","chave"}` | envia (a `chave` evita duplicar) |
| `{"type":"ping"}` | batimento |

| servidor → cliente | |
|---|---|
| `auth_ok`, `joined`, `pong` | confirmações |
| `message` | nova mensagem do grupo |
| `ack` | confirma o envio (traz a mensagem e a `chave`) |
| `error` | `code`, `message`, e `chave` quando é de um envio |

Fechamento com código 4401 = não autorizado. O histórico (`GET /api/grupos/{id}/mensagens`) e o envio por
HTTP (`POST`) continuam disponíveis. Origens permitidas: `config/WebSocketConfig.java` e `config/CorsConfig.java`.

## Erros

Falhas tratadas voltam como JSON `{status, code, message, fieldErrors}`; detalhes de SQL ficam só nos logs.

## Manutenção

`manutencao/` tem SQL para diagnosticar e corrigir associações de membros duplicadas (rodar manualmente, com backup).
