package run.halo.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import run.halo.app.extension.ExtensionClient;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.controller.Controller;
import run.halo.app.extension.controller.ControllerBuilder;
import run.halo.app.extension.controller.Reconciler;
import run.halo.links.extension.Link;
import run.halo.links.extension.LinkGroup;
import run.halo.links.rss.LinkFeedVisibilityStore;
import run.halo.links.support.QueryConditionEvaluator;

class LinkGroupReconcilerTest {

    @Test
    void shouldUpsertVisibilityForLinksInPrivateGroup() {
        var client = mock(ExtensionClient.class);
        var visibilityStore = mock(LinkFeedVisibilityStore.class);
        var links = List.of(
            link("public-flag", false, "friends", false),
            link("private-flag", true, "friends", false),
            link("other-group", false, "other", false),
            link("deleted-link", false, "friends", true)
        );
        when(client.fetch(LinkGroup.class, "friends"))
            .thenReturn(Optional.of(group("friends", true, false)));
        stubLinks(client, links);

        Reconciler.Result result = new LinkGroupReconciler(client, visibilityStore)
            .reconcile(new Reconciler.Request("friends"));

        assertThat(result).isEqualTo(Reconciler.Result.doNotRetry());
        verify(visibilityStore).upsertLinkVisibilities(Map.of(
            "public-flag", true,
            "private-flag", true
        ));
        verifyNoMoreInteractions(visibilityStore);
    }

    @Test
    void shouldRestorePublicVisibilityWhenGroupIsNoLongerPrivate() {
        var client = mock(ExtensionClient.class);
        var visibilityStore = mock(LinkFeedVisibilityStore.class);
        var links = List.of(
            link("public-flag", false, "friends", false),
            link("private-flag", true, "friends", false)
        );
        when(client.fetch(LinkGroup.class, "friends"))
            .thenReturn(Optional.of(group("friends", false, false)));
        stubLinks(client, links);

        new LinkGroupReconciler(client, visibilityStore)
            .reconcile(new Reconciler.Request("friends"));

        verify(visibilityStore).upsertLinkVisibilities(Map.of(
            "public-flag", false,
            "private-flag", true
        ));
    }

    @Test
    void shouldTreatDeletedGroupAsNotPrivate() {
        var client = mock(ExtensionClient.class);
        var visibilityStore = mock(LinkFeedVisibilityStore.class);
        var links = List.of(
            link("public-flag", false, "friends", false),
            link("private-flag", true, "friends", false)
        );
        when(client.fetch(LinkGroup.class, "friends"))
            .thenReturn(Optional.of(group("friends", true, true)));
        stubLinks(client, links);

        new LinkGroupReconciler(client, visibilityStore)
            .reconcile(new Reconciler.Request("friends"));

        verify(visibilityStore).upsertLinkVisibilities(Map.of(
            "public-flag", false,
            "private-flag", true
        ));
    }

    @Test
    void shouldNotWriteWhenGroupHasNoLinks() {
        var client = mock(ExtensionClient.class);
        var visibilityStore = mock(LinkFeedVisibilityStore.class);
        when(client.fetch(LinkGroup.class, "friends"))
            .thenReturn(Optional.of(group("friends", true, false)));
        stubLinks(client, List.of());

        new LinkGroupReconciler(client, visibilityStore)
            .reconcile(new Reconciler.Request("friends"));

        verifyNoInteractions(visibilityStore);
    }

    @Test
    void shouldWatchGroupsWithoutStartupResync() {
        var client = mock(ExtensionClient.class);
        var visibilityStore = mock(LinkFeedVisibilityStore.class);
        var builder = mock(ControllerBuilder.class);
        var controller = mock(Controller.class);
        when(builder.extension(any(LinkGroup.class))).thenReturn(builder);
        when(builder.syncAllOnStart(false)).thenReturn(builder);
        when(builder.build()).thenReturn(controller);

        Controller result = new LinkGroupReconciler(client, visibilityStore)
            .setupWith(builder);

        assertThat(result).isSameAs(controller);
        verify(builder).extension(any(LinkGroup.class));
        verify(builder).syncAllOnStart(false);
    }

    private static void stubLinks(ExtensionClient client, List<Link> links) {
        when(client.listAll(eq(Link.class), any(ListOptions.class), any(Sort.class)))
            .thenAnswer(invocation -> {
                ListOptions options = invocation.getArgument(1);
                return links.stream()
                    .filter(link -> QueryConditionEvaluator.matches(options, link))
                    .toList();
            });
    }

    private static LinkGroup group(String name, boolean privateGroup, boolean deleted) {
        var group = new LinkGroup();
        var metadata = new Metadata();
        metadata.setName(name);
        if (deleted) {
            metadata.setDeletionTimestamp(Instant.parse("2026-05-20T10:00:00Z"));
        }
        group.setMetadata(metadata);
        var spec = new LinkGroup.LinkGroupSpec();
        spec.setDisplayName(name);
        spec.setPrivateGroup(privateGroup);
        group.setSpec(spec);
        return group;
    }

    private static Link link(String name, boolean privateLink, String groupName,
        boolean deleted) {
        var link = new Link();
        var metadata = new Metadata();
        metadata.setName(name);
        if (deleted) {
            metadata.setDeletionTimestamp(Instant.parse("2026-05-20T10:00:00Z"));
        }
        link.setMetadata(metadata);
        var spec = new Link.LinkSpec();
        spec.setDisplayName(name);
        spec.setGroupName(groupName);
        spec.setPrivateLink(privateLink);
        link.setSpec(spec);
        return link;
    }
}
