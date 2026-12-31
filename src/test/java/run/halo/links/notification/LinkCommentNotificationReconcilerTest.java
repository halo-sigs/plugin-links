package run.halo.links.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.content.Comment;
import run.halo.app.extension.ExtensionClient;
import run.halo.app.extension.controller.Controller;
import run.halo.app.extension.controller.ControllerBuilder;
import run.halo.app.extension.controller.Reconciler;

@ExtendWith(MockitoExtension.class)
class LinkCommentNotificationReconcilerTest {

    @Mock
    ExtensionClient client;

    @Mock
    LinkCommentNotificationPublisher publisher;

    @Mock
    ControllerBuilder controllerBuilder;

    @Mock
    Controller controller;

    @Test
    void shouldPublishNewCommentAndIsolateFailuresWithoutRetry() {
        var comment = new Comment();
        when(client.fetch(Comment.class, "comment-a")).thenReturn(Optional.of(comment));
        when(publisher.publish(comment))
            .thenReturn(Mono.error(new IllegalStateException("notification failed")));
        var reconciler = new LinkCommentNotificationReconciler(client, publisher);

        assertThat(reconciler.reconcile(new Reconciler.Request("comment-a")))
            .isEqualTo(Reconciler.Result.doNotRetry());
        verify(publisher).publish(comment);
    }

    @Test
    void shouldIgnoreMissingComments() {
        when(client.fetch(Comment.class, "comment-missing")).thenReturn(Optional.empty());
        var reconciler = new LinkCommentNotificationReconciler(client, publisher);

        assertThat(reconciler.reconcile(new Reconciler.Request("comment-missing")))
            .isEqualTo(Reconciler.Result.doNotRetry());
        verify(publisher, never()).publish(any());
    }

    @Test
    void shouldConfigureAddOnlySingleWorkerWithoutStartupSync() {
        when(controllerBuilder.extension(any(Comment.class))).thenReturn(controllerBuilder);
        when(controllerBuilder.syncAllOnStart(anyBoolean())).thenReturn(controllerBuilder);
        when(controllerBuilder.workerCount(anyInt())).thenReturn(controllerBuilder);
        when(controllerBuilder.onUpdateMatcher(any())).thenReturn(controllerBuilder);
        when(controllerBuilder.onDeleteMatcher(any())).thenReturn(controllerBuilder);
        when(controllerBuilder.build()).thenReturn(controller);
        var reconciler = new LinkCommentNotificationReconciler(client, publisher);

        assertThat(reconciler.setupWith(controllerBuilder)).isSameAs(controller);
        verify(controllerBuilder).syncAllOnStart(false);
        verify(controllerBuilder).workerCount(1);
        verify(controllerBuilder).onUpdateMatcher(any());
        verify(controllerBuilder).onDeleteMatcher(any());
    }
}
