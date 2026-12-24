package com.neuedu.eldercare.pay.config;

import com.alipay.api.AlipayClient;
import com.alipay.api.DefaultAlipayClient;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 支付宝沙箱配置：从配置文件中读取沙箱参数，注册统一的支付宝请求客户端。
 *
 * <p>沙箱信息在 open.alipay.com 的「沙箱环境 -> 沙箱应用」中获取；密钥串里的
 * {@code \n} 在读取时还原成真实换行，方便直接在 properties 文件中粘贴私钥。
 */
@Configuration(proxyBeanMethods = false)
public class AlipayConfiguration {

    /** 沙箱 APPID。 */
    @Value("${eldercare.pay.app-id:}")
    private String appId;

    /** 应用私钥（密钥工具生成，自己保留）。 */
    @Value("${eldercare.pay.private-key:}")
    private String privateKey;

    /** 支付宝公钥（在沙箱页面粘贴应用公钥后由支付宝生成）。 */
    @Value("${eldercare.pay.alipay-public-key:}")
    private String alipayPublicKey;

    /** 沙箱网关地址。 */
    @Value("${eldercare.pay.gateway:https://openapi-sandbox.dl.alipaydev.com/gateway.do}")
    private String gateway;

    /** 支付完成后跳回本系统的地址。 */
    @Value("${eldercare.pay.return-url:http://localhost:8080}")
    private String returnUrl;

    /** 已配置好的沙箱参数（供支付服务读取与校验）。 */
    @Bean
    AlipayProperties alipayProperties() {
        return new AlipayProperties(
                appId,
                unescape(privateKey),
                unescape(alipayPublicKey),
                gateway,
                returnUrl);
    }

    /** 支付宝请求客户端：统一使用 RSA2 签名 + JSON 格式。 */
    @Bean
    AlipayClient alipayClient(AlipayProperties properties) {
        return new DefaultAlipayClient(
                properties.gateway(),
                properties.appId(),
                properties.privateKey(),
                "json",
                "UTF-8",
                properties.alipayPublicKey(),
                "RSA2");
    }

    /** 把 properties 中写死的 {@code \n} 还原为真实换行（PEM 密钥格式需要）。 */
    private static String unescape(String value) {
        return value == null ? "" : value.replace("\\n", "\n");
    }

    /** 支付宝沙箱参数快照。 */
    public record AlipayProperties(
            String appId,
            String privateKey,
            String alipayPublicKey,
            String gateway,
            String returnUrl) {}
}
