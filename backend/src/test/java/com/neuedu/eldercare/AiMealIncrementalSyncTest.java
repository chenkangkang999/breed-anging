package com.neuedu.eldercare;

import static com.neuedu.eldercare.dao.Database.map;
import static com.neuedu.eldercare.dao.Database.number;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.config.DeepSeekClient;
import com.neuedu.eldercare.dao.Database;
import com.neuedu.eldercare.dao.DemoDataSeeder;
import com.neuedu.eldercare.dao.SchemaInitializer;
import com.neuedu.eldercare.service.AiMealService;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.UUID;

class AiMealIncrementalSyncTest {
    @Test
    void reviewsReuseExistingTagsAndAddOnlyMissingFoodTags() {
        var dataSource =
                new DriverManagerDataSource(
                        "jdbc:h2:mem:meal_tags_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                        "sa",
                        "");
        var db =
                new Database(
                        new JdbcTemplate(dataSource),
                        new TransactionTemplate(new DataSourceTransactionManager(dataSource)));
        new SchemaInitializer(db, mock(DemoDataSeeder.class)).initialize();

        long customerId =
                number(
                        db.insert("customers", map("customerName", "模拟长者", "status", "在住"))
                                .get("id"));
        long taggedFoodId = number(db.insert("foods", map("foodName", "小米粥")).get("id"));
        long newFoodId = number(db.insert("foods", map("foodName", "山药")).get("id"));
        db.insert("diet_tags", map("customerId", customerId, "tag", "低糖"));
        db.insert("food_tags", map("foodId", taggedFoodId, "tag", "清淡"));

        var deepSeek = mock(DeepSeekClient.class);
        when(deepSeek.chat(anyString(), contains("\"customers\""), eq(true)))
                .thenReturn(
                        """
                        {"customers":[{"id":%d,"tags":["低糖"]}]}
                        """
                                .formatted(customerId));
        when(deepSeek.chat(anyString(), contains("\"foods\""), eq(true)))
                .thenReturn(
                        """
                        {"foods":[{"id":%d,"tags":["软食"]}]}
                        """
                                .formatted(newFoodId));
        var service = new AiMealService(db, deepSeek, new ObjectMapper());
        Map<String, Object> admin = map("role", "ADMIN");

        assertTrue((Boolean) service.review(admin, "周一").get("synced"));
        assertFalse((Boolean) service.review(admin, "周一").get("synced"));
        assertEquals(1, db.all("diet_tags").size());
        assertEquals(2, db.all("food_tags").size());
        assertEquals("软食", db.findBy("food_tags", "foodId", newFoodId).get(0).get("tag"));

        verify(deepSeek)
                .chat(
                        anyString(),
                        argThat(prompt -> prompt.contains("山药") && !prompt.contains("小米粥")),
                        eq(true));
        verifyNoMoreInteractions(deepSeek);
    }
}
