'use strict';

/*
 * Tela de monitoria. Sem build e sem biblioteca: le a API do proprio servico (/api/v1/monitor/*) e desenha
 * tabelas e graficos em SVG. Cores vem das classes do monitor.css (nenhum hexadecimal aqui).
 */
(function () {
  const API = 'api/v1/monitor';
  const ATUALIZACAO_PADRAO_MS = 15000;
  const SVG_NS = 'http://www.w3.org/2000/svg';

  const estado = {
    minutos: 60,
    visao: null,       // { snapshot, alerts } da ultima resposta boa
    meta: null,
    historico: null,   // lista de pontos
    resolvidos: [],
    erro: null,
    ultimaResposta: null,
  };

  // ---------- utilitarios ----------
  function el(tag, attrs, filhos) {
    const no = document.createElement(tag);
    if (attrs) {
      Object.entries(attrs).forEach(([k, v]) => {
        if (v === null || v === undefined || v === false) return;
        if (k === 'texto') no.textContent = v;
        else if (k === 'classe') no.className = v;
        else no.setAttribute(k, v === true ? '' : v);
      });
    }
    (filhos || []).forEach((f) => { if (f !== null && f !== undefined) no.append(f); });
    return no;
  }

  function svg(tag, attrs) {
    const no = document.createElementNS(SVG_NS, tag);
    Object.entries(attrs || {}).forEach(([k, v]) => no.setAttribute(k, v));
    return no;
  }

  function trocar(alvo, ...nos) {
    alvo.replaceChildren(...nos);
  }

  const numero = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 2 });
  const hora = new Intl.DateTimeFormat('pt-BR', { hour: '2-digit', minute: '2-digit' });
  const horaSeg = new Intl.DateTimeFormat('pt-BR', { hour: '2-digit', minute: '2-digit', second: '2-digit' });

  function fmtTaxa(v) {
    if (v === null || v === undefined) return '–';
    if (v === 0) return '0';
    if (v < 0.01) return '< 0,01';
    return numero.format(v < 10 ? Math.round(v * 100) / 100 : Math.round(v * 10) / 10);
  }
  function fmtPct(v) {
    if (v === null || v === undefined) return '–';
    if (v === 0) return '0%';
    if (v < 0.001) return '< 0,1%';
    return numero.format(Math.round(v * 1000) / 10) + '%';
  }
  function fmtSeg(v) {
    if (v === null || v === undefined) return '–';
    if (v < 1) return numero.format(Math.round(v * 1000)) + ' ms';
    return numero.format(Math.round(v * 10) / 10) + ' s';
  }
  function fmtDuracao(seg) {
    if (seg === null || seg === undefined) return '–';
    const d = Math.floor(seg / 86400);
    const h = Math.floor((seg % 86400) / 3600);
    const m = Math.floor((seg % 3600) / 60);
    if (d > 0) return d + ' d ' + h + ' h';
    if (h > 0) return h + ' h ' + m + ' min';
    return Math.max(m, 0) + ' min';
  }
  function haQuanto(iso) {
    const s = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 1000));
    if (s < 60) return 'há ' + s + ' s';
    if (s < 3600) return 'há ' + Math.floor(s / 60) + ' min';
    return 'há ' + fmtDuracao(s);
  }

  async function buscar(caminho) {
    const resposta = await fetch(API + caminho, { headers: { Accept: 'application/json' }, cache: 'no-store' });
    if (resposta.status === 401) {
      throw new Error('Sessão expirada: recarregue a página para entrar de novo.');
    }
    if (!resposta.ok) throw new Error('O serviço respondeu HTTP ' + resposta.status + '.');
    const corpo = await resposta.json();
    if (!corpo.success) throw new Error((corpo.error && corpo.error.message) || 'Resposta inválida.');
    return corpo;
  }

  // ---------- estados de carregamento ----------
  function carregando(alvo, texto) {
    trocar(alvo, el('div', { classe: 'estado' }, [el('div', { classe: 'girando' }), el('span', { texto: texto || 'Carregando' })]));
  }
  function vazio(alvo, texto) {
    trocar(alvo, el('div', { classe: 'estado' }, [el('span', { texto })]));
  }
  function falha(alvo, texto) {
    trocar(alvo, el('div', { classe: 'estado erro' }, [el('strong', { texto: 'Não foi possível carregar' }), el('span', { texto })]));
  }

  // ---------- situacao ----------
  function nivelServico(s) {
    if (!s.up) return 'critico';
    if (s.health && s.health !== 'UP') return 'atencao';
    if (s.errorRatio !== null && s.errorRatio > 0.05) return 'atencao';
    return 'ok';
  }
  function textoSituacao(s) {
    if (!s.up) return 'Fora do ar';
    if (s.health && s.health !== 'UP' && s.health !== 'UNKNOWN') return 'Saúde ' + s.health;
    if (s.health === 'UNKNOWN') return 'Sem saúde';
    return 'No ar';
  }
  function situacao(nivel, texto) {
    return el('span', { classe: 'situacao ' + nivel }, [el('span', { classe: 'ponto' }), el('span', { texto })]);
  }
  function nivelGeral(snapshot, alertas, minInstancias) {
    if (!snapshot) return ['', 'Aguardando coleta'];
    const g = snapshot.gateway;
    const fora = snapshot.services.filter((s) => !s.up).length;
    const disparando = alertas.filter((a) => a.state === 'FIRING');
    if (g.instancesUp === 0) return ['critico', 'Gateway fora do ar'];
    if (fora > 0) return ['critico', fora + (fora === 1 ? ' serviço fora do ar' : ' serviços fora do ar')];
    if (disparando.some((a) => a.severity === 'critical')) return ['critico', 'Alerta crítico'];
    if (g.instancesUp < minInstancias || disparando.length > 0) return ['atencao', 'Degradado'];
    return ['ok', 'Tudo no ar'];
  }

  // ---------- graficos ----------
  function serieDe(pontos, extrair) {
    return pontos.map((p) => [new Date(p.timestamp).getTime(), extrair(p)]);
  }

  function mini(serie, largura, altura) {
    const caixa = svg('svg', { viewBox: '0 0 ' + largura + ' ' + altura, preserveAspectRatio: 'none', 'aria-hidden': 'true' });
    const validos = serie.filter(([, v]) => v !== null && v !== undefined);
    if (validos.length < 2) return caixa;
    const x0 = validos[0][0];
    const x1 = validos[validos.length - 1][0];
    const max = Math.max(...validos.map(([, v]) => v), 1e-9);
    const px = (t) => ((t - x0) / Math.max(x1 - x0, 1)) * largura;
    const py = (v) => altura - 1 - (v / max) * (altura - 3);
    const d = validos.map(([t, v], i) => (i ? 'L' : 'M') + px(t).toFixed(1) + ' ' + py(v).toFixed(1)).join(' ');
    caixa.append(svg('path', { class: 'mini-area', d: d + ' L' + px(x1).toFixed(1) + ' ' + altura + ' L0 ' + altura + ' Z' }));
    caixa.append(svg('path', { class: 'mini-linha', d }));
    return caixa;
  }

  // Passo "redondo" (1, 2, 2,5, 5 x 10^n) para ~4 linhas de grade; o teto e o primeiro multiplo do passo acima do maximo.
  function escalaBonita(max) {
    if (max <= 0) return [1, 0.25];
    const passoBruto = max / 4;
    const potencia = Math.pow(10, Math.floor(Math.log10(passoBruto)));
    const passo = [1, 2, 2.5, 5, 10].map((m) => m * potencia).find((p) => p >= passoBruto);
    return [Math.ceil(max / passo - 1e-9) * passo, passo];
  }

  function graficoTrafego(alvo, pontos) {
    if (!pontos || pontos.length === 0) { vazio(alvo, 'Sem histórico no período. A primeira taxa aparece na segunda coleta.'); return; }
    const total = serieDe(pontos, (p) => p.gatewayRequestsPerSecond);
    const erros = serieDe(pontos, (p) => (p.gatewayByStatus && p.gatewayByStatus['5xx'] !== undefined ? p.gatewayByStatus['5xx'] : (p.gatewayRequestsPerSecond === null ? null : 0)));
    const validos = total.filter(([, v]) => v !== null);
    if (validos.length < 2) { vazio(alvo, 'Ainda sem pontos suficientes. A taxa aparece a partir da segunda coleta.'); return; }

    const caixa = alvo.getBoundingClientRect();
    const largura = Math.max(Math.floor(caixa.width), 200);
    const altura = Math.max(Math.floor(caixa.height), 140);
    const m = { topo: 8, dir: 10, base: 20, esq: 44 };
    const w = largura - m.esq - m.dir;
    const h = altura - m.topo - m.base;
    const x0 = total[0][0];
    const x1 = total[total.length - 1][0];
    const [teto, passo] = escalaBonita(Math.max(...validos.map(([, v]) => v)));
    const px = (t) => m.esq + ((t - x0) / Math.max(x1 - x0, 1)) * w;
    const py = (v) => m.topo + h - (v / teto) * h;

    const grafico = svg('svg', { width: largura, height: altura, role: 'img', 'aria-label': 'Requisições por segundo do gateway' });
    for (let v = 0; v <= teto + 1e-9; v += passo) {
      grafico.append(svg('line', { class: 'grade', x1: m.esq, x2: m.esq + w, y1: py(v), y2: py(v) }));
      const rotulo = svg('text', { x: m.esq - 6, y: py(v) + 3, 'text-anchor': 'end' });
      rotulo.textContent = fmtTaxa(v);
      grafico.append(rotulo);
    }
    const marcas = Math.max(2, Math.min(6, Math.floor(w / 90)));
    for (let i = 0; i <= marcas; i++) {
      const t = x0 + ((x1 - x0) * i) / marcas;
      const rotulo = svg('text', { x: px(t), y: altura - 5, 'text-anchor': i === 0 ? 'start' : (i === marcas ? 'end' : 'middle') });
      rotulo.textContent = hora.format(new Date(t));
      grafico.append(rotulo);
    }

    const caminho = (serie) => {
      let d = '';
      let aberto = false;
      serie.forEach(([t, v]) => {
        if (v === null || v === undefined) { aberto = false; return; }
        d += (aberto ? 'L' : 'M') + px(t).toFixed(1) + ' ' + py(v).toFixed(1) + ' ';
        aberto = true;
      });
      return d.trim();
    };
    const dTotal = caminho(total);
    const primeiro = validos[0];
    const ultimo = validos[validos.length - 1];
    grafico.append(svg('path', { class: 'area-total', d: dTotal + ' L' + px(ultimo[0]).toFixed(1) + ' ' + py(0) + ' L' + px(primeiro[0]).toFixed(1) + ' ' + py(0) + ' Z' }));
    grafico.append(svg('path', { class: 'linha-total', d: dTotal }));
    grafico.append(svg('path', { class: 'linha-erro', d: caminho(erros) }));

    // Leitura pelo cursor: regua vertical + dica com os dois valores.
    const regua = svg('line', { class: 'regua', y1: m.topo, y2: m.topo + h, visibility: 'hidden' });
    const ptTotal = svg('circle', { class: 'marcador-total', r: 4, visibility: 'hidden' });
    const ptErro = svg('circle', { class: 'marcador-erro', r: 4, visibility: 'hidden' });
    grafico.append(regua, ptTotal, ptErro);
    const dica = el('div', { classe: 'dica', hidden: true });
    grafico.addEventListener('mousemove', (ev) => {
      const r = grafico.getBoundingClientRect();
      const x = ev.clientX - r.left;
      let melhor = 0;
      total.forEach(([t], i) => { if (Math.abs(px(t) - x) < Math.abs(px(total[melhor][0]) - x)) melhor = i; });
      const [t, v] = total[melhor];
      const e = erros[melhor][1];
      if (v === null) { dica.hidden = true; return; }
      [regua, ptTotal, ptErro].forEach((n) => n.setAttribute('visibility', 'visible'));
      regua.setAttribute('x1', px(t)); regua.setAttribute('x2', px(t));
      ptTotal.setAttribute('cx', px(t)); ptTotal.setAttribute('cy', py(v));
      ptErro.setAttribute('cx', px(t)); ptErro.setAttribute('cy', py(e || 0));
      dica.textContent = horaSeg.format(new Date(t)) + '  ·  total ' + fmtTaxa(v) + ' req/s  ·  5xx ' + fmtTaxa(e) + ' req/s';
      dica.hidden = false;
      const esquerda = Math.min(px(t) + 10, largura - dica.offsetWidth - 4);
      dica.style.left = Math.max(esquerda, 0) + 'px';
      dica.style.top = '4px';
    });
    grafico.addEventListener('mouseleave', () => {
      dica.hidden = true;
      [regua, ptTotal, ptErro].forEach((n) => n.setAttribute('visibility', 'hidden'));
    });
    trocar(alvo, grafico, dica);
  }

  // ---------- KPIs ----------
  function kpi(rotulo, valor, detalhe, nivel, serie) {
    const linha = el('div', { classe: 'linha' }, [el('div', { classe: 'valor', texto: valor })]);
    if (serie) {
      const s = mini(serie, 90, 30);
      s.setAttribute('class', 'mini');
      linha.append(s);
    }
    return el('div', { classe: 'kpi ' + (nivel || '') }, [
      el('div', { classe: 'rotulo', texto: rotulo }), linha, el('div', { classe: 'detalhe', texto: detalhe || '' }),
    ]);
  }

  function desenharKpis() {
    const alvo = document.getElementById('kpis');
    const visao = estado.visao;
    if (!visao) {
      if (estado.erro) falha(alvo, estado.erro); else carregando(alvo, 'Carregando indicadores');
      return;
    }
    const snap = visao.snapshot;
    if (!snap) { vazio(alvo, 'Aguardando a primeira coleta (até ' + (estado.meta.scrapeIntervalSeconds || 15) + ' s após o serviço subir).'); return; }
    const g = snap.gateway;
    const minInst = estado.meta.minGatewayInstances || 2;
    const servUp = snap.services.filter((s) => s.up).length;
    const pontos = estado.historico || [];
    const ativos = visao.alerts.filter((a) => a.state === 'FIRING');
    const pendentes = visao.alerts.filter((a) => a.state === 'PENDING');
    trocar(alvo,
      kpi('Instâncias do gateway', g.instancesUp + ' de ' + g.instancesTotal, 'mínimo ' + minInst,
        g.instancesUp === 0 ? 'critico' : (g.instancesUp < minInst ? 'atencao' : 'ok')),
      kpi('Serviços no ar', servUp + ' de ' + snap.services.length,
        servUp === snap.services.length ? 'todos respondendo' : snap.services.filter((s) => !s.up).map((s) => s.name).join(', ') + ' fora',
        servUp === snap.services.length ? 'ok' : 'critico'),
      kpi('Requisições por segundo', fmtTaxa(g.requestsPerSecond), 'gateway, todas as instâncias', '',
        serieDe(pontos, (p) => p.gatewayRequestsPerSecond)),
      kpi('Erros 5xx', fmtPct(g.errorRatio), 'das respostas do gateway',
        g.errorRatio === null ? '' : (g.errorRatio > 0.05 ? 'critico' : (g.errorRatio > 0.01 ? 'atencao' : 'ok')),
        serieDe(pontos, (p) => p.gatewayErrorRatio)),
      kpi('Latência p95', fmtSeg(g.p95Seconds), 'gateway, sem as rotas lentas',
        g.p95Seconds === null ? '' : (g.p95Seconds > 10 ? 'critico' : (g.p95Seconds > 3 ? 'atencao' : 'ok')),
        serieDe(pontos, (p) => p.gatewayP95Seconds)),
      kpi('Alertas disparando', String(ativos.length), pendentes.length ? pendentes.length + ' em observação' : 'nenhum em observação',
        ativos.some((a) => a.severity === 'critical') ? 'critico' : (ativos.length ? 'atencao' : 'ok')));
  }

  // ---------- servicos ----------
  function barraHeap(ratio) {
    if (ratio === null || ratio === undefined) return el('span', { texto: '–' });
    const nivel = ratio > 0.85 ? 'critico' : (ratio > 0.7 ? 'atencao' : '');
    const preenchido = el('div', { classe: 'preenchido' });
    preenchido.style.width = Math.min(100, Math.round(ratio * 100)) + '%';
    return el('div', { classe: 'barra-dado ' + nivel }, [el('span', { texto: fmtPct(ratio) }), el('div', { classe: 'trilho' }, [preenchido])]);
  }

  function tendencia(texto, serie) {
    return el('span', { classe: 'celula-tendencia' }, [el('span', { texto }), mini(serie, 64, 20)]);
  }

  function desenharServicos() {
    const alvo = document.getElementById('servicos');
    const visao = estado.visao;
    if (!visao) { if (estado.erro) falha(alvo, estado.erro); else carregando(alvo); return; }
    if (!visao.snapshot) { vazio(alvo, 'Aguardando a primeira coleta.'); return; }
    const pontos = estado.historico || [];
    const linhas = visao.snapshot.services.map((s) => {
      const doServico = (campo) => serieDe(pontos, (p) => {
        const sp = p.services.find((x) => x.name === s.name);
        return sp ? sp[campo] : null;
      });
      return el('tr', null, [
        el('td', { classe: 'nome' }, [document.createTextNode(s.name), el('span', { classe: 'discreto', texto: s.instance, title: s.instance })]),
        el('td', null, [situacao(nivelServico(s), textoSituacao(s))]),
        el('td', { classe: 'num' }, [tendencia(fmtTaxa(s.requestsPerSecond), doServico('requestsPerSecond'))]),
        el('td', { classe: 'num', texto: fmtPct(s.errorRatio) }),
        el('td', { classe: 'num' }, [tendencia(fmtSeg(s.p95Seconds), doServico('p95Seconds'))]),
        el('td', { classe: 'num' }, [barraHeap(s.heapRatio)]),
        el('td', { classe: 'num', texto: s.cpu === null || s.cpu === undefined ? '–' : fmtPct(s.cpu) }),
        el('td', { classe: 'num', texto: s.up ? fmtDuracao(s.uptimeSeconds) : '–', title: s.error || '' }),
      ]);
    });
    const cabecalho = el('thead', null, [el('tr', null, [
      el('th', { texto: 'Serviço' }), el('th', { texto: 'Situação' }), el('th', { classe: 'num', texto: 'Req/s' }),
      el('th', { classe: 'num', texto: 'Erros 5xx' }), el('th', { classe: 'num', texto: 'Latência p95' }),
      el('th', { classe: 'num', texto: 'Heap' }), el('th', { classe: 'num', texto: 'CPU' }), el('th', { classe: 'num', texto: 'No ar há' }),
    ])]);
    const foraDoAr = visao.snapshot.services.filter((s) => !s.up && s.error);
    const corpo = [el('table', null, [cabecalho, el('tbody', null, linhas)])];
    if (foraDoAr.length) {
      corpo.push(el('div', { classe: 'secao-lista', texto: 'Motivo da falha de coleta' }));
      corpo.push(el('table', null, [el('tbody', null, foraDoAr.map((s) => el('tr', null, [
        el('td', { classe: 'nome', texto: s.name }), el('td', { classe: 'erro-texto', texto: s.error }),
      ])))]));
    }
    trocar(alvo, ...corpo);
  }

  // ---------- alertas ----------
  function itemAlerta(a, resolvido) {
    const rotulos = Object.entries(a.labels || {}).map(([k, v]) => k + '=' + v).join(' ');
    const quando = resolvido
      ? 'resolvido ' + haQuanto(a.endedAt) + ' · durou ' + fmtDuracao((new Date(a.endedAt) - new Date(a.since)) / 1000)
      : (a.state === 'FIRING' ? 'disparando desde ' + horaSeg.format(new Date(a.firingAt)) : 'em observação ' + haQuanto(a.since));
    return el('li', { classe: (resolvido ? 'resolvido ' : '') + a.severity }, [
      el('span', { classe: 'marca' }),
      el('div', { classe: 'titulo' }, [
        el('span', { texto: a.name }),
        el('span', { classe: 'etiqueta', texto: resolvido ? 'resolvido' : (a.state === 'FIRING' ? a.severity : 'pendente') }),
        rotulos ? el('span', { classe: 'quando', texto: rotulos }) : null,
      ]),
      el('div', null, [el('div', { texto: a.summary }), el('div', { classe: 'quando', texto: quando })]),
    ]);
  }

  function desenharAlertas() {
    const alvo = document.getElementById('alertas');
    const visao = estado.visao;
    if (!visao) { if (estado.erro) falha(alvo, estado.erro); else carregando(alvo); return; }
    document.getElementById('alertas-sub').textContent = estado.alertmanager
      ? 'enviados ao Alertmanager (e-mail pelo n8n)'
      : 'só na tela: Alertmanager não configurado';
    const ativos = visao.alerts;
    const resolvidos = estado.resolvidos.slice(0, 10);
    if (ativos.length === 0 && resolvidos.length === 0) { vazio(alvo, 'Nenhum alerta ativo nem resolvido recentemente.'); return; }
    const partes = [];
    if (ativos.length) {
      partes.push(el('ul', { classe: 'alertas' }, ativos.map((a) => itemAlerta(a, false))));
    } else {
      partes.push(el('div', { classe: 'estado' }, [el('span', { texto: 'Nenhum alerta ativo.' })]));
    }
    if (resolvidos.length) {
      partes.push(el('div', { classe: 'secao-lista', texto: 'Resolvidos recentemente' }));
      partes.push(el('ul', { classe: 'alertas' }, resolvidos.map((a) => itemAlerta(a, true))));
    }
    trocar(alvo, ...partes);
  }

  // ---------- consumidores e instancias ----------
  function desenharConsumidores() {
    const alvo = document.getElementById('consumidores');
    const visao = estado.visao;
    if (!visao) { if (estado.erro) falha(alvo, estado.erro); else carregando(alvo); return; }
    if (!visao.snapshot) { vazio(alvo, 'Aguardando a primeira coleta.'); return; }
    const consumidores = visao.snapshot.gateway.consumers || [];
    if (consumidores.length === 0) { vazio(alvo, 'Sem tráfego no último intervalo de coleta.'); return; }
    const max = Math.max(...consumidores.map((c) => c.requestsPerSecond), 1e-9);
    const linhas = consumidores.map((c) => {
      const preenchido = el('div', { classe: 'preenchido' });
      preenchido.style.width = Math.round((c.requestsPerSecond / max) * 100) + '%';
      return el('tr', null, [
        el('td', { classe: 'nome', texto: c.consumer, title: c.consumer }),
        el('td', { classe: 'num' }, [el('div', { classe: 'barra-dado' }, [el('span', { texto: fmtTaxa(c.requestsPerSecond) }), el('div', { classe: 'trilho' }, [preenchido])])]),
        el('td', { classe: 'num', texto: fmtTaxa(c.clientErrorsPerSecond) }),
        el('td', { classe: 'num', texto: fmtTaxa(c.serverErrorsPerSecond) }),
      ]);
    });
    trocar(alvo, el('table', null, [
      el('thead', null, [el('tr', null, [el('th', { texto: 'Consumidor' }), el('th', { classe: 'num', texto: 'Req/s' }),
        el('th', { classe: 'num', texto: '4xx/s' }), el('th', { classe: 'num', texto: '5xx/s' })])]),
      el('tbody', null, linhas),
    ]));
  }

  function desenharInstancias() {
    const alvo = document.getElementById('instancias');
    const visao = estado.visao;
    if (!visao) { if (estado.erro) falha(alvo, estado.erro); else carregando(alvo); return; }
    if (!visao.snapshot) { vazio(alvo, 'Aguardando a primeira coleta.'); return; }
    const g = visao.snapshot.gateway;
    if (g.instances.length === 0) { vazio(alvo, 'Nenhuma instância encontrada no DNS da rede gateway-backend.'); return; }
    const linhas = g.instances.map((i) => el('tr', { title: i.error || '' }, [
      el('td', { classe: 'nome', texto: i.instance }),
      el('td', null, [situacao(i.up ? (i.health === 'UP' ? 'ok' : 'atencao') : 'critico', i.up ? 'No ar' : 'Fora do ar')]),
      el('td', { classe: 'num', texto: fmtTaxa(i.requestsPerSecond) }),
      el('td', { classe: 'num', texto: fmtPct(i.heapRatio) }),
      el('td', { classe: 'num', texto: i.up ? fmtDuracao(i.uptimeSeconds) : '–' }),
    ]));
    const partes = [el('table', null, [
      el('thead', null, [el('tr', null, [el('th', { texto: 'Instância' }), el('th', { texto: 'Situação' }),
        el('th', { classe: 'num', texto: 'Req/s' }), el('th', { classe: 'num', texto: 'Heap' }), el('th', { classe: 'num', texto: 'No ar há' })])]),
      el('tbody', null, linhas),
    ])];
    if (g.openCircuits.length) {
      partes.push(el('div', { classe: 'secao-lista', texto: 'Circuit breakers abertos' }));
      partes.push(el('table', null, [el('tbody', null, g.openCircuits.map((c) => el('tr', null, [
        el('td', { classe: 'nome', texto: c }), el('td', null, [situacao('critico', 'Recusando chamadas')]),
      ])))]));
    }
    trocar(alvo, ...partes);
  }

  // ---------- topo ----------
  function desenharTopo() {
    const selo = document.getElementById('selo-geral');
    const texto = document.getElementById('selo-texto');
    const atualizado = document.getElementById('atualizado');
    const aviso = document.getElementById('aviso');
    if (estado.erro && estado.visao) {
      aviso.textContent = estado.erro + ' Mostrando os dados de ' + haQuanto(estado.ultimaResposta) + '.';
      aviso.hidden = false;
    } else {
      aviso.hidden = true;
    }
    if (!estado.visao) {
      selo.className = 'selo';
      texto.textContent = estado.erro ? 'Sem dados' : 'Carregando';
      return;
    }
    const [nivel, rotulo] = nivelGeral(estado.visao.snapshot, estado.visao.alerts, estado.meta.minGatewayInstances || 2);
    selo.className = 'selo ' + nivel;
    texto.textContent = rotulo;
    atualizado.textContent = estado.visao.snapshot
      ? 'Coleta das ' + horaSeg.format(new Date(estado.visao.snapshot.timestamp)) + ' (' + haQuanto(estado.visao.snapshot.timestamp) + '), a cada ' + estado.meta.scrapeIntervalSeconds + ' s'
      : 'Aguardando a primeira coleta';
  }

  function desenharTudo() {
    desenharTopo();
    desenharKpis();
    desenharServicos();
    desenharAlertas();
    desenharConsumidores();
    desenharInstancias();
    const alvo = document.getElementById('grafico-trafego');
    if (estado.historico) graficoTrafego(alvo, estado.historico);
    else if (estado.erro) falha(alvo, estado.erro);
    else carregando(alvo);
  }

  // ---------- ciclo de atualizacao ----------
  let temporizador = null;

  async function atualizar() {
    clearTimeout(temporizador);
    try {
      const [visao, historico, alertas] = await Promise.all([
        buscar('/overview'), buscar('/history?minutes=' + estado.minutos), buscar('/alerts'),
      ]);
      estado.visao = visao.data;
      estado.meta = visao.meta || {};
      estado.historico = historico.data;
      estado.resolvidos = alertas.data.recentlyResolved || [];
      estado.alertmanager = Boolean(alertas.meta && alertas.meta.alertmanager);
      estado.erro = null;
      estado.ultimaResposta = new Date().toISOString();
    } catch (e) {
      estado.erro = e.message || 'Falha de rede.';
    }
    desenharTudo();
    const intervalo = estado.meta && estado.meta.scrapeIntervalSeconds ? estado.meta.scrapeIntervalSeconds * 1000 : ATUALIZACAO_PADRAO_MS;
    temporizador = setTimeout(atualizar, intervalo);
  }

  function iniciar() {
    document.querySelectorAll('#periodo button').forEach((botao) => {
      botao.addEventListener('click', () => {
        document.querySelectorAll('#periodo button').forEach((b) => b.setAttribute('aria-pressed', String(b === botao)));
        estado.minutos = Number(botao.dataset.minutos);
        estado.historico = null;
        desenharTudo();
        atualizar();
      });
    });
    let espera = null;
    window.addEventListener('resize', () => {
      clearTimeout(espera);
      espera = setTimeout(() => { if (estado.historico) graficoTrafego(document.getElementById('grafico-trafego'), estado.historico); }, 150);
    });
    // O texto "ha N s" envelhece entre as coletas.
    setInterval(desenharTopo, 5000);
    desenharTudo();
    atualizar();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', iniciar);
  else iniciar();
}());
