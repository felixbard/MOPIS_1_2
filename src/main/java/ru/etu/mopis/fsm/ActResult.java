package ru.etu.mopis.fsm;

import java.util.List;

import ru.etu.mopis.event.EventDelivery;

/**
 * Внутренний результат {@link ProcessEngine#act}: состояние до/после, принятое решение,
 * идентификаторы созданных сообщений и все попытки доставки, порождённые командой.
 */
public record ActResult(String stateBefore,
                        String stateAfter,
                        String lastActionId,
                        List<String> emittedEventIds,
                        List<EventDelivery> deliveries) {

    public ActResult {
        emittedEventIds = emittedEventIds == null ? List.of() : List.copyOf(emittedEventIds);
        deliveries = deliveries == null ? List.of() : List.copyOf(deliveries);
    }
}
