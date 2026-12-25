package run.halo.links.notification;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class LinkNotificationSubscriptionServiceTest {

    @Mock
    LinkApplicationNotificationSubscriptionManager applicationManager;

    @Mock
    LinkCommentNotificationSubscriptionManager commentManager;

    @Test
    void shouldAttemptBothNotificationLifecyclesWhenOneFails() {
        when(applicationManager.reconcile())
            .thenReturn(Mono.error(new IllegalStateException("application failed")));
        when(commentManager.reconcile()).thenReturn(Mono.just(true));
        when(applicationManager.cleanup())
            .thenReturn(Mono.error(new IllegalStateException("application cleanup failed")));
        when(commentManager.cleanup()).thenReturn(Mono.empty());
        var service = new LinkNotificationSubscriptionService(applicationManager,
            commentManager);

        StepVerifier.create(service.reconcileAll())
            .expectError(IllegalStateException.class)
            .verify();
        StepVerifier.create(service.cleanupAll())
            .expectError(IllegalStateException.class)
            .verify();

        verify(commentManager).reconcile();
        verify(commentManager).cleanup();
    }
}
