package com.neuedu.eldercare.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.service.EmbeddingClient;
import com.neuedu.eldercare.service.KnowledgeStore;
import com.neuedu.eldercare.service.MemoryStore;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * AI 记忆与知识库装配：Redis 短期记忆 + Qdrant 长期记忆 + 知识库 RAG + 本地 embedding 客户端。
 *
 * <p>关键设计：Redis 连接是懒加载的（不主动探测），Docker 没启动时后端照常启动、 记忆功能自动降级为空，不会拖垮院务问答主流程。
 */
@Configuration
@PropertySource(value = "classpath:application-ai.properties", ignoreResourceNotFound = true)
@EnableConfigurationProperties({AiMemoryProperties.class, AiKnowledgeProperties.class})
public class AiMemoryConfiguration {

    /** Redis 连接工厂：懒连接，后端启动不依赖 Redis 在线。 */
    @Bean(destroyMethod = "destroy")
    LettuceConnectionFactory memoryRedisConnectionFactory(AiMemoryProperties props) {
        LettuceConnectionFactory factory =
                new LettuceConnectionFactory(
                        new RedisStandaloneConfiguration(props.redisHost(), props.redisPort()));
        factory.setValidateConnection(false);
        return factory;
    }

    @Bean
    StringRedisTemplate memoryRedisTemplate(LettuceConnectionFactory factory) {
        return new StringRedisTemplate(factory);
    }

    @Bean
    EmbeddingClient embeddingClient(AiMemoryProperties props) {
        return new EmbeddingClient(props);
    }

    @Bean
    MemoryStore memoryStore(
            AiMemoryProperties props,
            StringRedisTemplate redis,
            EmbeddingClient embedding,
            ObjectMapper json) {
        return new MemoryStore(props, redis, embedding, json);
    }

    /** 知识库 RAG：解析 classpath 下 knowledge/*.md 并装配检索服务。 */
    @Bean
    KnowledgeStore knowledgeStore(
            AiKnowledgeProperties props, EmbeddingClient embedding, ObjectMapper json)
            throws IOException {
        Resource[] resources =
                new PathMatchingResourcePatternResolver().getResources("classpath*:knowledge/*.md");
        Arrays.sort(resources, Comparator.comparing(Resource::getFilename));
        return new KnowledgeStore(props, embedding, json, List.of(resources));
    }
}
