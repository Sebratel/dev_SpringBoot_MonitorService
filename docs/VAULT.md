# Segredos no HashiCorp Vault (stage)

Em stage, o serviço lê as suas variáveis do Vault ao iniciar. Na stack ficam só `VAULT_ROLE_ID` e `VAULT_SECRET_ID`.

- Liga sozinho quando `VAULT_ROLE_ID` está na stack. Sem ele, valem as variáveis do Portainer.
- Segredo: `secret/monitor-service/staging` (KV v2). AppRole e política: `monitor-service-staging`, só com leitura nesse caminho.
- Chaves: `MONITOR_USER`, `MONITOR_PASS`, `MONITOR_ALERTMANAGER_URL`. Mesmo nome das variáveis; não crie chaves vazias.
- O valor do Vault vence a variável de mesmo nome. Se a chave não existir lá, vale a variável da stack.
- Vault bloqueado, inacessível ou IDs errados: o serviço **não sobe**. Depois de reiniciar o host, desbloqueie o Vault
  primeiro. Se ele cair com o serviço no ar, nada acontece.

Passo a passo (política, valores, IDs e rollback): `docs/VAULT.md` do
[splitters-service](https://github.com/Sebratel/dev_SpringBoot_SplittersService/blob/staging/docs/VAULT.md), trocando o
caminho e o nome do AppRole.
