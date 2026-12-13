package com.neuedu.eldercare.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.neuedu.eldercare.service.KnowledgeStore.Chunk;

import org.junit.jupiter.api.Test;

import java.util.List;

/** 知识库分块逻辑测试：按大小切块、记录所属小节、段落不丢内容。 */
class KnowledgeStoreTest {

    /** 分块不会超过设定大小，且所有段落内容都进了某个分块、没有丢失。 */
    @Test
    void chunkPacksParagraphsIntoChunksUpToSizeLimit() {
        String markdown = "# 标题一\n\n第一段内容比较短。\n\n第二段内容也不算长。\n\n# 标题二\n\n第三段。";

        List<Chunk> chunks = KnowledgeStore.chunk("示例.md", markdown, 20);

        assertThat(chunks).isNotEmpty();
        for (Chunk chunk : chunks) {
            assertThat(chunk.text().length()).isLessThanOrEqualTo(20);
            assertThat(chunk.doc()).isEqualTo("示例.md");
        }
        // 所有内容都进了某个分块，没有丢
        String joined = String.join("\n", chunks.stream().map(Chunk::text).toList());
        assertThat(joined).contains("第一段内容比较短", "第二段内容也不算长", "第三段");
    }

    @Test
    void chunkRecordsNearestHeadingAsSection() {
        String markdown = "# 退住申请\n\n需要向管理员提交退住申请。\n\n# 费用说明\n\n收费与房间和护理级别有关。";

        List<Chunk> chunks = KnowledgeStore.chunk("05-退住与费用说明.md", markdown, 200);

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).section()).isEqualTo("费用说明");
    }

    @Test
    void chunkHardSplitsOverlongParagraph() {
        String longText = "超".repeat(75);
        String markdown = "# 长段落\n\n" + longText;

        List<Chunk> chunks = KnowledgeStore.chunk("长文.md", markdown, 40);

        assertThat(chunks.size()).isGreaterThan(1);
        for (Chunk chunk : chunks) {
            assertThat(chunk.text().length()).isLessThanOrEqualTo(40);
        }
        assertThat(String.join("", chunks.stream().map(Chunk::text).toList()))
                .contains(longText.substring(0, 10));
    }
}
