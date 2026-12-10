package br.com.sebratel.monitor.collector;

import br.com.sebratel.monitor.config.MonitorProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

/**
 * Descobre as instancias do gateway pelo DNS do Docker: o nome do servico na rede devolve um registro A por replica.
 * Escalar ou recriar o gateway nao exige mudar nada aqui.
 */
@Slf4j
@Component
public class GatewayInstanceResolver {

    private final String dnsName;

    public GatewayInstanceResolver(MonitorProperties properties) {
        this.dnsName = properties.gateway().dnsName();
    }

    public List<String> resolve() {
        try {
            return Arrays.stream(InetAddress.getAllByName(dnsName)).map(InetAddress::getHostAddress).distinct().sorted().toList();
        } catch (UnknownHostException e) {
            log.warn("Nenhuma instancia do gateway encontrada em {}", dnsName);
            return List.of();
        }
    }
}
