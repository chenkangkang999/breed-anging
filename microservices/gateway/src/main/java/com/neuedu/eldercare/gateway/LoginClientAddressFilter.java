package com.neuedu.eldercare.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/** 让原登录限流仍按浏览器与网关的实际连接地址计数。 */
@Component
@Order(-1)
final class LoginClientAddressFilter implements GlobalFilter {
    private static final String CLIENT_HEADER = "X-Eldercare-Client";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var request = exchange.getRequest();
        if (request.getMethod() != HttpMethod.POST
                || !"/api/auth/login".equals(request.getPath().value())) {
            return chain.filter(exchange);
        }

        var peer = request.getRemoteAddress();
        var forwarded = request.mutate().headers(headers -> {
            headers.remove(CLIENT_HEADER);
            if (peer != null && peer.getAddress() != null) {
                headers.set(CLIENT_HEADER, peer.getAddress().getHostAddress());
            }
        }).build();
        return chain.filter(exchange.mutate().request(forwarded).build());
    }
}
