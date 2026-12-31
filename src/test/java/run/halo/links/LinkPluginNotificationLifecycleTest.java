package run.halo.links;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import run.halo.app.extension.SchemeManager;
import run.halo.app.plugin.PluginContext;
import run.halo.links.notification.LinkNotificationSubscriptionService;

@ExtendWith(MockitoExtension.class)
class LinkPluginNotificationLifecycleTest {

    @Mock
    PluginContext pluginContext;

    @Mock
    SchemeManager schemeManager;

    @Mock
    LinkNotificationSubscriptionService notificationSubscriptionService;

    @Test
    void shouldReconcileOnStartAndCleanupOnStop() {
        when(notificationSubscriptionService.reconcileAll()).thenReturn(Mono.empty());
        when(notificationSubscriptionService.cleanupAll()).thenReturn(Mono.empty());
        var plugin = new LinkPlugin(pluginContext, schemeManager,
            notificationSubscriptionService);

        plugin.start();
        plugin.stop();

        verify(notificationSubscriptionService).reconcileAll();
        verify(notificationSubscriptionService).cleanupAll();
    }

    @Test
    void shouldKeepLifecycleAvailableWhenNotificationCleanupFails() {
        when(notificationSubscriptionService.reconcileAll())
            .thenReturn(Mono.error(new IllegalStateException("start failed")));
        when(notificationSubscriptionService.cleanupAll())
            .thenReturn(Mono.error(new IllegalStateException("stop failed")));
        var plugin = new LinkPlugin(pluginContext, schemeManager,
            notificationSubscriptionService);

        assertThatCode(plugin::start).doesNotThrowAnyException();
        assertThatCode(plugin::stop).doesNotThrowAnyException();
    }

    @Test
    void shouldBoundNotificationCleanupWaitOnStop() {
        when(notificationSubscriptionService.cleanupAll()).thenReturn(Mono.never());
        var plugin = new LinkPlugin(pluginContext, schemeManager,
            notificationSubscriptionService, Duration.ofMillis(10));

        assertTimeoutPreemptively(Duration.ofSeconds(5), plugin::stop);
    }
}
