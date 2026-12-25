package run.halo.links.notification;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.PluginConfigUpdatedEvent;

@ExtendWith(MockitoExtension.class)
class LinkNotificationConfigListenerTest {

    @Mock
    LinkNotificationSubscriptionService subscriptionService;

    @Mock
    PluginConfigUpdatedEvent event;

    @Test
    void shouldReconcileWhenPluginSettingsChange() {
        when(subscriptionService.reconcileAll()).thenReturn(Mono.empty());
        var listener = new LinkNotificationConfigListener(subscriptionService);

        listener.onConfigUpdated(event);

        verify(subscriptionService).reconcileAll();
    }

    @Test
    void shouldIsolateReconciliationFailureFromSettingsUpdate() {
        when(subscriptionService.reconcileAll())
            .thenReturn(Mono.error(new IllegalStateException("failed")));
        var listener = new LinkNotificationConfigListener(subscriptionService);

        assertThatCode(() -> listener.onConfigUpdated(event)).doesNotThrowAnyException();
    }
}
