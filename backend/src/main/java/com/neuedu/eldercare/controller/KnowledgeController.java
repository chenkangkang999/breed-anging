package com.neuedu.eldercare.controller;

import com.neuedu.eldercare.service.AccountService;
import com.neuedu.eldercare.service.KnowledgeStore;
import com.neuedu.eldercare.service.KnowledgeStore.Hit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 知识库 RAG 管理接口：重建索引（管理员）、文档清单与语义检索（登录可用）。 */
@RestController
@RequestMapping("/api/ai/knowledge")
public class KnowledgeController {

    /** 语义检索请求体。 */
    public record SearchRequest(String question) {}

    private final AccountService accounts;
    private final KnowledgeStore knowledge;

    public KnowledgeController(AccountService accounts, KnowledgeStore knowledge) {
        this.accounts = accounts;
        this.knowledge = knowledge;
    }

    /** 重新解析全部 Markdown 文档并重建向量索引，仅管理员可用。 */
    @PostMapping("/rebuild")
    Map<String, Object> rebuild(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        Map<String, Object> user = accounts.current(auth);
        AccountService.adminOnly(user);
        int chunks = knowledge.rebuild();
        return Map.of("chunks", chunks, "docs", knowledge.documents());
    }

    /** 文档清单与分块数（登录可用）。 */
    @GetMapping("/docs")
    List<Map<String, Object>> docs(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        accounts.current(auth);
        return knowledge.documents();
    }

    /** 语义检索（登录可用）。 */
    @PostMapping("/search")
    List<Hit> search(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody SearchRequest request) {
        accounts.current(auth);
        return knowledge.search(request.question() == null ? "" : request.question().strip());
    }
}
