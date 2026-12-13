package com.neuedu.eldercare.controller;

import com.neuedu.eldercare.service.AccountService;
import com.neuedu.eldercare.service.AiAssistantService;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 院务问答、护理交班和工作台助手接口。 */
@RestController
@RequestMapping("/api/ai")
public class AiAssistantController {

    private final AccountService accounts;
    private final AiAssistantService assistant;

    public AiAssistantController(AccountService accounts, AiAssistantService assistant) {
        this.accounts = accounts;
        this.assistant = assistant;
    }

    @PostMapping("/service-chat")
    AiAssistantService.Reply serviceChat(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody AiAssistantService.ChatRequest request) {
        Map<String, Object> user = accounts.current(auth);
        return assistant.serviceChat(user, request);
    }

    /** 重新开始：清空当前账号在指定角色下的服务端对话记忆（Redis 短期记忆）。 */
    @PostMapping("/service-chat/{role}/reset")
    Map<String, Boolean> resetChat(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String role) {
        assistant.resetChat(accounts.current(auth), role);
        return Map.of("ok", true);
    }

    @PostMapping("/shift-draft")
    AiAssistantService.Reply shiftDraft(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody AiAssistantService.ShiftRequest request) {
        accounts.current(auth);
        return assistant.shiftDraft(request);
    }

    @PostMapping("/workbench/{tool}")
    AiAssistantService.Reply workbench(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tool,
            @RequestBody AiAssistantService.WorkbenchRequest request) {
        return assistant.workbench(accounts.current(auth), tool, request);
    }
}
