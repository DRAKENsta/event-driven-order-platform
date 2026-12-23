package com.ordersaga.order.saga;

import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SagaTimeoutSweeper {

  private static final Logger log = LoggerFactory.getLogger(SagaTimeoutSweeper.class);

  private final SagaInstanceRepository sagaRepository;
  private final OrderSagaOrchestrator orchestrator;
  private final long timeoutMs;

  public SagaTimeoutSweeper(
      SagaInstanceRepository sagaRepository,
      OrderSagaOrchestrator orchestrator,
      @Value("${platform.saga.timeout-ms:60000}") long timeoutMs) {
    this.sagaRepository = sagaRepository;
    this.orchestrator = orchestrator;
    this.timeoutMs = timeoutMs;
  }

  @Scheduled(fixedDelayString = "${platform.saga.sweep-interval-ms:5000}")
  @Transactional
  public void sweep() {
    Instant cutoff = Instant.now().minusMillis(timeoutMs);
    List<SagaInstance> stale =
        sagaRepository.findByStateInAndUpdatedAtBefore(
            List.of(
                SagaState.AWAITING_INVENTORY,
                SagaState.AWAITING_PAYMENT,
                SagaState.COMPENSATING_INVENTORY),
            cutoff);
    for (SagaInstance saga : stale) {
      log.warn("Timing out saga {} in state {}", saga.getId(), saga.getState());
      orchestrator.timeout(saga);
    }
  }
}
