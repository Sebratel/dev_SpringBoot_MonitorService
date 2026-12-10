# dev_SpringBoot_MonitorService

Tela de monitoria do **API Gateway** (`Sebratel/dev_SpringBoot_Gateway`) e dos 6 serviços atrás dele.
Serviço **monitor-service**, porta **8107**.

Substitui a stack Prometheus + Grafana que ficava dentro do repositório do gateway (`monitoring/`): a Sebratel já tem um
Grafana, e o que faltava era **uma tela só com a situação de tudo que está ligado ao gateway**.

## O que a tela mostra
- **Indicadores:** instâncias do gateway no ar, serviços no ar, requisições/s, erros 5xx, latência p95, alertas disparando.
- **Serviços:** situação (`/actuator/health`), req/s e p95 com tendência no período, erros 5xx, heap, CPU, tempo no ar e o
  motivo quando a coleta falha.
- **Alertas:** ativos (disparando e em observação) e os últimos resolvidos.
- **Tráfego do gateway** (total e 5xx), **consumidores** (cada sistema com credencial própria) e **instâncias** (balanceamento
  e circuit breakers abertos).

Períodos de 15 min, 1 h e 6 h; atualiza a cada coleta (15 s).

## Como funciona
```
monitor-service --(a cada 15 s, rede gateway-backend)--> api-gateway:8086 /actuator/prometheus, /actuator/health (cada instância, pelo DNS)
                                                     \-> <servico>-service-stage:810x /actuator/prometheus, /actuator/health
        |-- histórico das últimas 6 h em memória --> tela (/) e API (/api/v1/monitor/*)
        \-- regras de alerta --> Alertmanager (stack monitoring-containers) --> n8n --> e-mail
```
- Nada muda no gateway nem nos serviços: eles já expõem `/actuator/prometheus` na rede privada.
- Taxas e p95 são calculados como o `rate()` e o `histogram_quantile()` do Prometheus, comparando duas coletas seguidas.
  O p95 do gateway ignora as rotas `slow-*` (relatórios de minutos).
- **Histórico só em memória** (6 h, some no restart). Histórico longo e painéis livres ficam no Grafana da Sebratel.

### Alertas
Mesmas regras que existiam no Prometheus do gateway, com os mesmos nomes (o e-mail não muda), mais circuito aberto:

| Alerta | Condição | Por | Gravidade |
|---|---|---|---|
| `GatewayForaDoAr` | nenhuma instância responde | 1 min | critical |
| `GatewayComMenosInstancias` | menos de `MONITOR_GATEWAY_MIN_INSTANCES` (2) | 2 min | warning |
| `ServicoForaDoAr` | serviço não responde (rótulo `service`) | 1 min | critical |
| `TaxaDeErro5xxAlta` | > 5% de 5xx no gateway, com > 0,1 req/s | 5 min | warning |
| `LatenciaP95Alta` | p95 do gateway > 10 s | 10 min | warning |
| `CircuitoAberto` | circuit breaker aberto (rótulo `circuit`) | 1 min | warning |
| `ConsumidorRecebendo403Ou429` | consumidor com > 1 resposta 4xx/s | 10 min | info |
| `HeapAlta` | heap > 85% (gateway ou serviço) | 10 min | warning |

Todo alerta leva `origem=api-gateway`. Disparando, é reenviado a cada 1 min; ao resolver, vai com `endsAt`.
Sem `MONITOR_ALERTMANAGER_URL`, os alertas aparecem só na tela.

## API
Todas exigem login (Basic) e usam o envelope padrão (`success`/`data`/`meta`).

| Método | Rota | Retorno |
|---|---|---|
| `GET` | `/api/v1/monitor/overview` | última coleta + alertas ativos |
| `GET` | `/api/v1/monitor/history?minutes=60` | pontos do período (1 a 1440 min; no máximo 240 pontos) |
| `GET` | `/api/v1/monitor/alerts` | alertas ativos e últimos resolvidos |

`/actuator/health` é público (healthcheck do Docker).

## Desenvolvimento
O `sebratel-java-parent` vem do GitHub Packages (token `read:packages` no `~/.m2/settings.xml`, servidor `github`).

```bash
./mvnw verify          # testes + Checkstyle + JaCoCo
MONITOR_USER=eu MONITOR_PASS=troque ./mvnw spring-boot:run
```

Variáveis: ver `.env.example`. A tela é HTML/CSS/JS sem build (`src/main/resources/static`), seguindo a paleta e a conta de
altura do padrão de dashboards da Sebratel; os gráficos são SVG desenhados à mão (nenhuma biblioteca externa, CSP `'self'`).

## Deploy em staging (Portainer)
Stack a partir do Git: este repositório, branch `staging`, arquivo `docker-compose-stage.yml`. Imagem
`ghcr.io/sebratel/monitor-service:staging`, publicada pelo GitHub Actions (`staging-image.yml`) a cada push em `staging`.
Ao fim do workflow, o webhook da stack no Portainer (segredo `PORTAINER_MONITOR_WEBHOOK_URL`) faz o pull da imagem e o
redeploy, como no gateway. Sem o segredo, o workflow só avisa e o redeploy fica manual.

1. Suba antes a stack do gateway (cria a rede `gateway-backend`) e a `monitoring-containers`.
2. No *Environment* da stack: `MONITOR_USER` e `MONITOR_PASS` (obrigatórios). `MONITOR_ALERTMANAGER_URL` é opcional
   (padrão `http://monitoring-alertmanager:9093`).
3. A tela abre em `http://<IP-do-host>:8107` (a porta é publicada no host; sem DNS). É HTTP puro com login Basic: restrinja a 8107
   por firewall. Com domínio e HTTPS no futuro, use um proxy host no NPM para `monitor-service-stage:8107` (rede `proxy`).
4. Na stack, ative o **Webhook** e grave a URL no segredo do repositório:
   `gh secret set PORTAINER_MONITOR_WEBHOOK_URL --repo Sebratel/dev_SpringBoot_MonitorService` (o comando pede o valor).
5. Ao subir esta stack, **remova a stack `api-gateway-monitoring`** (Prometheus + Grafana do gateway), senão os alertas
   chegam em dobro.
