package com.neuedu.eldercare.customer.config;

import org.apache.catalina.connector.Connector;
import org.apache.coyote.http11.Http11NioProtocol;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

/**
 * 局域网（LAN）连接配置。
 *
 * <p>安全策略：主监听器必须绑定回环地址（127.0.0.1），只对本机开放；
 * 需要供局域网内其他设备访问时，再通过配置 {@code eldercare.lan-address} 添加一个
 * 绑定到指定局域网 IPv4 地址的额外 Tomcat 连接器。
 */
@Configuration(proxyBeanMethods = false)
public class LanConnectorConfiguration {

    /** IPv4 单个八位组的正则片段（0~255）。 */
    private static final String OCTET = "(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])";

    /** 完整 IPv4 地址的正则表达式。 */
    private static final Pattern IPV4 = Pattern.compile(OCTET + "(?:\\." + OCTET + "){3}");

    /**
     * 注册一个 Tomcat 定制器：当配置了局域网地址时，追加一个额外连接器。
     *
     * @param lanAddress 局域网地址配置，来自 {@code eldercare.lan-address}，默认空（不开放局域网）
     */
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> lanConnector(
            @Value("${eldercare.lan-address:}") String lanAddress) {
        return factory -> {
            // 未配置局域网地址时保持默认行为，不开放额外连接器
            if (lanAddress.isEmpty()) {
                return;
            }
            InetAddress address = parseLanAddress(lanAddress);
            // 安全约束：主监听器必须绑定回环地址，避免把服务直接暴露到局域网
            if (factory.getAddress() == null || !factory.getAddress().isLoopbackAddress()) {
                throw new IllegalStateException(
                        "The primary Eldercare listener must use a loopback address in LAN mode.");
            }
            // 局域网模式需要固定端口，否则客户端无法稳定访问
            if (factory.getPort() <= 0) {
                throw new IllegalStateException("LAN mode requires a fixed HTTP port.");
            }
            Http11NioProtocol protocol = new Http11NioProtocol();
            protocol.setAddress(address);
            Connector connector = new Connector(protocol);
            connector.setPort(factory.getPort());
            factory.addAdditionalTomcatConnectors(connector);
        };
    }

    /**
     * 解析并校验局域网地址。
     *
     * <p>只允许具体的、非回环、非组播的 IPv4 地址，避免误配置为 0.0.0.0
     * 或 127.0.0.1 这类不安全 / 无意义的地址。
     */
    private static InetAddress parseLanAddress(String value) {
        String message = "eldercare.lan-address must be a specific non-loopback IPv4 address.";
        if (!IPV4.matcher(value).matches()) {
            throw new IllegalArgumentException(message);
        }
        try {
            InetAddress address = InetAddress.getByName(value);
            if (address.isAnyLocalAddress()
                    || address.isLoopbackAddress()
                    || address.isMulticastAddress()) {
                throw new IllegalArgumentException(message);
            }
            return address;
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException(message, e);
        }
    }
}
