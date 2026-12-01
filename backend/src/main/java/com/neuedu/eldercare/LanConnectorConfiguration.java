package com.neuedu.eldercare;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;
import org.apache.catalina.connector.Connector;
import org.apache.coyote.http11.Http11NioProtocol;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class LanConnectorConfiguration {
  private static final String OCTET = "(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])";
  private static final Pattern IPV4 = Pattern.compile(OCTET + "(?:\\." + OCTET + "){3}");

  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> lanConnector(
      @Value("${eldercare.lan-address:}") String lanAddress) {
    return factory -> {
      if (lanAddress.isEmpty()) {
        return;
      }
      InetAddress address = parseLanAddress(lanAddress);
      if (factory.getAddress() == null || !factory.getAddress().isLoopbackAddress()) {
        throw new IllegalStateException("The primary Eldercare listener must use a loopback address in LAN mode.");
      }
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

  private static InetAddress parseLanAddress(String value) {
    String message = "eldercare.lan-address must be a specific non-loopback IPv4 address.";
    if (!IPV4.matcher(value).matches()) {
      throw new IllegalArgumentException(message);
    }
    try {
      InetAddress address = InetAddress.getByName(value);
      if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isMulticastAddress()) {
        throw new IllegalArgumentException(message);
      }
      return address;
    } catch (UnknownHostException e) {
      throw new IllegalArgumentException(message, e);
    }
  }
}
