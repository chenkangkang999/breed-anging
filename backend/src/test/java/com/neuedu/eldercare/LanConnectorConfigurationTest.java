package com.neuedu.eldercare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.neuedu.eldercare.config.LanConnectorConfiguration;

import org.apache.coyote.http11.Http11NioProtocol;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;

import java.net.InetAddress;

/** 局域网连接器配置单元测试：验证默认不加监听器、只开放指定地址、拒绝非法地址。 */
class LanConnectorConfigurationTest {
    private final LanConnectorConfiguration configuration = new LanConnectorConfiguration();

    /** 默认（未配置局域网地址）不添加额外监听器。 */
    @Test
    void defaultDoesNotAddAListener() {
        var factory = new TomcatServletWebServerFactory(8080);

        configuration.lanConnector("").customize(factory);

        assertTrue(factory.getAdditionalTomcatConnectors().isEmpty());
    }

    /** 配置局域网地址后，仅在指定地址、同端口添加一个连接器。 */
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

    /** 拒绝 0.0.0.0、回环、组播、主机名等非法地址。 */
    @ParameterizedTest
    @ValueSource(strings = {"0.0.0.0", "127.9.8.7", "224.0.0.1", "::", "localhost", "10.0.0.256"})
    void refusesAddressesThatAreNotOneLanHost(String address) {
        var factory = new TomcatServletWebServerFactory(8080);

        assertThrows(
                IllegalArgumentException.class,
                () -> configuration.lanConnector(address).customize(factory));
        assertTrue(factory.getAdditionalTomcatConnectors().isEmpty());
    }
}
