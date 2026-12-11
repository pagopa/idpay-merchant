package it.gov.pagopa.merchant.service.merchant;

import it.gov.pagopa.merchant.model.MerchantBlacklistEntry;
import it.gov.pagopa.merchant.repository.MerchantBlacklistRepository;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistDeniedException;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistUnavailableException;
import java.util.List;
import java.util.Set;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MerchantBlacklistServiceTest {
    private final MongoTemplate mongoTemplate = mock(MongoTemplate.class);
    private final MerchantBlacklistService service =
            new MerchantBlacklistService(new MerchantBlacklistRepository(mongoTemplate));

    @Test
    void queriesActiveEntriesByInitiativeAndEitherIdentifier() {
        when(mongoTemplate.findDistinct(any(Query.class), eq("initiativeId"),
                eq(MerchantBlacklistEntry.class), eq(String.class))).thenReturn(List.of("a"));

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

    @Test
    void allowsAdhesionWhenVatNumberDoesNotMatch() {
        when(mongoTemplate.findDistinct(any(Query.class), eq("initiativeId"),
                eq(MerchantBlacklistEntry.class), eq(String.class))).thenReturn(List.of());

        assertDoesNotThrow(() -> service.checkAdhesion("a", null, "01234567890"));
    }

    @Test
    void deniesAdhesionWhenFiscalCodeMatches() {
        when(mongoTemplate.findDistinct(any(Query.class), eq("initiativeId"),
                eq(MerchantBlacklistEntry.class), eq(String.class))).thenReturn(List.of("a"));

        assertThrows(MerchantBlacklistDeniedException.class,
                () -> service.checkAdhesion("a", "ABCDEF12G34H567I", " "));
    }

    @Test
    void reportsUnavailableWhenMongoFails() {
        var failure = new DataAccessResourceFailureException("Mongo unavailable");
        when(mongoTemplate.findDistinct(any(Query.class), eq("initiativeId"),
                eq(MerchantBlacklistEntry.class), eq(String.class))).thenThrow(failure);

        var error = assertThrows(MerchantBlacklistUnavailableException.class,
                () -> service.checkAdhesion("a", null, "01234567890"));
        assertSame(failure, error.getCause());
    }

    @Test
    void rejectsMissingIdentifiersWithoutQueryingMongo() {
        assertThrows(MerchantBlacklistUnavailableException.class,
                () -> service.checkAdhesion("a", null, " "));
        verifyNoInteractions(mongoTemplate);
    }

    @Test
    void skipsLookupWhenNoInitiativesAreRequested() {
        assertEquals(Set.of(), service.findBlockedInitiatives(List.of(), null, null));
        verifyNoInteractions(mongoTemplate);
    }
}
