package ru.mealcard.service;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import ru.mealcard.dao.AppChangerDao;
import ru.mealcard.dto.entity.TransactionUpdateDTO;
import ru.mealcard.models.AppChangerTransEntity;
import ru.mealcard.service.processor.MessageProcessor;
import ru.mealcard.service.processor.ProcessorRegister;
import ru.mealcard.repository.TransRepository;
import ru.mealcard.service.processing.ProcessingService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@QuarkusTest
class ProcessingServiceTest {

    @InjectMock
    AppChangerDao dao;

    @InjectMock
    TransRepository transRepository;

    @InjectMock
    ProcessorRegister processorRegistry;

    @Inject
    ProcessingService processingService;

    // Заглушка для теста
    static class TestMessageProcessor implements MessageProcessor {
        @Override
        public String getSystemId() { return "GRU"; }

        @Override
        public TransactionUpdateDTO process(String json, Long transId) {
            if (json.contains("invalid")) {
                throw new RuntimeException("Invalid data");
            }
            return TransactionUpdateDTO.builder()
                    .transId(transId)
                    .status("DONE")
                    .respData("{\"result\":\"ok\"}")
                    .build();
        }
    }

    private final TestMessageProcessor testProcessor = new TestMessageProcessor();

    @BeforeEach
    void setUp() {

        when(processorRegistry.getProcessor("GRU")).thenReturn(testProcessor);
    }

    @Test
    void shouldProcessTransactionSuccessfully() {
        AppChangerTransEntity trans = new AppChangerTransEntity();
        trans.id = 1L;
        trans.setSystemId("GRU");
        trans.setReqData("{\"account\":\"4276000000000001\",\"operation\":\"CR\"}");
        trans.setStatus("NEW");

        when(transRepository.findNewTransactions(anyInt())).thenReturn(List.of(trans));

        processingService.processPending();

        verify(dao).markTransProcessing(eq(trans));
        verify(dao).updateAfterProcessing(argThat(dto ->
                dto.getTransId().equals(1L) && "DONE".equals(dto.getStatus())
        ));
        verify(dao, never()).markTransAsError(any(), any());
    }

    @Test
    void shouldMarkAsErrorWhenProcessingFails() {
        AppChangerTransEntity trans = new AppChangerTransEntity();
        trans.id = 2L;
        trans.setSystemId("GRU");
        trans.setReqData("{\"invalid\":true}");

        when(transRepository.findNewTransactions(anyInt())).thenReturn(List.of(trans));

        processingService.processPending();

        verify(dao).markTransProcessing(eq(trans));
        verify(dao).markTransAsError(eq(trans), any(RuntimeException.class));
        verify(dao, never()).updateAfterProcessing(any());
    }
}
