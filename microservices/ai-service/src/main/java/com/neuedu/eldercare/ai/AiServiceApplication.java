package com.neuedu.eldercare.ai;

import com.neuedu.eldercare.config.AiMemoryConfiguration;
import com.neuedu.eldercare.config.DeepSeekConfiguration;
import com.neuedu.eldercare.controller.AiAssistantController;
import com.neuedu.eldercare.controller.ApiExceptionHandler;
import com.neuedu.eldercare.controller.KnowledgeController;
import com.neuedu.eldercare.dao.Database;
import com.neuedu.eldercare.dao.DemoDataSeeder;
import com.neuedu.eldercare.dao.SchemaInitializer;
import com.neuedu.eldercare.service.AccountService;
import com.neuedu.eldercare.service.AiAssistantService;
import com.neuedu.eldercare.service.AiServiceDesk;
import com.neuedu.eldercare.service.DemoAccounts;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** 独立承载原有 AI 接口，并直接复用同一个共享库会话校验。 */
@SpringBootApplication
@Import({
    AiAssistantController.class, KnowledgeController.class, ApiExceptionHandler.class,
    AiAssistantService.class, AiServiceDesk.class, AiMemoryConfiguration.class,
    DeepSeekConfiguration.class, AccountService.class, DemoAccounts.class,
    Database.class, SchemaInitializer.class, DemoDataSeeder.class
})
public class AiServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiServiceApplication.class, args);
    }

    @Bean
    BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
