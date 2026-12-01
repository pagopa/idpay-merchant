package it.gov.pagopa.merchant.service.merchant;

import it.gov.pagopa.merchant.model.MerchantBlacklistEntry;
import java.util.List;
import java.util.Set;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MerchantBlacklistServiceTest {
    @Test
    void queriesActiveEntriesByInitiativeAndEitherIdentifier() {
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);
        when(mongoTemplate.findDistinct(any(Query.class), eq("initiativeId"),
                eq(MerchantBlacklistEntry.class), eq(String.class))).thenReturn(List.of("a"));

        MerchantBlacklistService service = new MerchantBlacklistService(mongoTemplate);
        assertEquals(Set.of("a"), service.findBlockedInitiatives(List.of("a", "b"),
                " abcdef12g34h567i ", "01234567890"));

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).findDistinct(query.capture(), eq("initiativeId"),
                eq(MerchantBlacklistEntry.class), eq(String.class));
        Document filter = query.getValue().getQueryObject();
        assertEquals(new Document("$in", List.of("a", "b")), filter.get("initiativeId"));
        assertEquals(true, filter.get("enabled"));
        assertEquals(List.of(new Document("fiscalCode", "ABCDEF12G34H567I"),
                new Document("vatNumber", "01234567890")), filter.get("$or"));
    }
}
