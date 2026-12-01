package com.neuedu.eldercare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import org.apache.coyote.http11.Http11NioProtocol;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;

class LanConnectorConfigurationTest {
  private final LanConnectorConfiguration configuration = new LanConnectorConfiguration();

  @Test
  void defaultDoesNotAddAListener() {
    var factory = new TomcatServletWebServerFactory(8080);

    configuration.lanConnector("").customize(factory);

    assertTrue(factory.getAdditionalTomcatConnectors().isEmpty());
  }

  @Test
  void lanAddsOnlyTheSelectedAddressOnTheSamePort() throws Exception {
    var factory = new TomcatServletWebServerFactory(8042);
    factory.setAddress(InetAddress.getByName("127.0.0.1"));

    configuration.lanConnector("192.168.20.22").customize(factory);

    assertEquals(1, factory.getAdditionalTomcatConnectors().size());
    var connector = factory.getAdditionalTomcatConnectors().get(0);
    var protocol = (Http11NioProtocol) connector.getProtocolHandler();
    assertEquals("192.168.20.22", protocol.getAddress().getHostAddress());
    assertEquals(8042, connector.getPort());
    assertEquals("127.0.0.1", factory.getAddress().getHostAddress());
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.0.0.0", "127.9.8.7", "224.0.0.1", "::", "localhost", "10.0.0.256"})
  void refusesAddressesThatAreNotOneLanHost(String address) {
    var factory = new TomcatServletWebServerFactory(8080);

    assertThrows(IllegalArgumentException.class, () -> configuration.lanConnector(address).customize(factory));
    assertTrue(factory.getAdditionalTomcatConnectors().isEmpty());
  }
}
