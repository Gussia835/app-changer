package ru.mealcard.service;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.BeforeEach;
import ru.mealcard.client.DispatcherClient;
import ru.mealcard.dao.AppChangerDao;
import ru.mealcard.dto.dispatcher.response.DatasourceGroup;
import ru.mealcard.dto.dispatcher.response.DispatcherResponseDTO;
import ru.mealcard.dto.internal.IncomingMessageCommand;
import ru.mealcard.dto.kafka.GruEventDTO;
import ru.mealcard.dto.kafka.GruIncomingDTO;
import ru.mealcard.models.AppChangerIoMsgsEntity;
import ru.mealcard.models.AppChangerTransEntity;
import ru.mealcard.repository.IoMsgsRepository;
import ru.mealcard.repository.TransRepository;
import ru.mealcard.service.in.IngestionService;
import ru.mealcard.service.processing.ProcessingService;
import org.junit.jupiter.api.Test;
import ru.mealcard.dto.response.ResponseData;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@QuarkusTest
class IngestionServiceTest {

    @Inject
    IngestionService ingestionService;

    @Inject
    TransRepository transRepository;

    @BeforeEach
    @Transactional
    void cleanUp() {
        // Очищаем таблицу транзакций перед каждым тестом
        transRepository.deleteAll();
    }

    @Test
    void shouldPersistKafkaMessageToDatabase() {
        String rawJson = """
            {
              "requestId": "test-req-001",
              "systemId": "GRU",
              "eventType": "BALANCE",
              "entityType": "ACCOUNT",
              "events": [{"id":"1","systemAccount":"4276000000000001","operation":"CR","xalfa":"500"}]
            }
            """;

        ingestionService.processFromKafka(rawJson);

        AppChangerTransEntity trans = transRepository.findByRequestId("test-req-001");
        assertNotNull(trans);
        assertEquals("NEW", trans.getStatus());
        assertEquals("GRU", trans.getSystemId());
        assertTrue(trans.getReqData().contains("4276000000000001"));
    }
}