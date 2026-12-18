package ru.mealcard.service.processing;

import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import ru.mealcard.dao.AppChangerDao;
import ru.mealcard.dto.entity.TransactionUpdateDTO;
import ru.mealcard.models.AppChangerTransEntity;
import ru.mealcard.service.processor.MessageProcessor;
import ru.mealcard.service.processor.ProcessorRegister;
import ru.mealcard.repository.TransRepository;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.List;

@ApplicationScoped
public class ProcessingService {

    @Inject
    TransRepository transRepository;

    @Inject
    ProcessorRegister processorRegistry;

    @Inject
    AppChangerDao dao;

    @Inject
    MeterRegistry meterRegistry;

    @ConfigProperty(name = "app-changer.batch-size", defaultValue = "50")
    private int limit;

    @Scheduled(every = "${app-changer.process.interval:2s}")
    @Transactional
    public void processPending() {

        List<AppChangerTransEntity> records = transRepository.findNewTransactions(limit);

        for (AppChangerTransEntity trans : records) {
            try {
                dao.markTransProcessing(trans);

                String currSystemId = trans.getSystemId();
                MessageProcessor currProcessor = processorRegistry.getProcessor(currSystemId);

                TransactionUpdateDTO updateDTO = currProcessor.process(trans.getReqData(), trans.id);

                dao.updateAfterProcessing(updateDTO);
                meterRegistry.counter("itone_changer_requests_total", "result", "success").increment();

            } catch (Exception e) {
                Log.error("Failed to process transaction: " + trans.id, e);
                dao.markTransAsError(trans, e);
                meterRegistry.counter("itone_changer_requests_total", "result", "processing_error").increment();
            }

        }
    }

}
