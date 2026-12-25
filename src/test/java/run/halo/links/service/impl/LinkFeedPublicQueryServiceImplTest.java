package run.halo.links.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Sort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ReactivePresentationExtensionClient;
import run.halo.links.extension.Link;
import run.halo.links.rss.LinkFeedItem;
import run.halo.links.rss.LinkFeedItemQuery;
import run.halo.links.rss.LinkFeedItemStore;
import run.halo.links.rss.LinkFeedStorageUnavailableException;
import run.halo.links.rss.LinkFeedVisibilityScope;
import run.halo.links.service.LinkPublicQueryService;
import run.halo.links.vo.LinkFeedItemVo;
import run.halo.links.vo.LinkGroupVo;

class LinkFeedPublicQueryServiceImplTest {

    @Test
    void shouldReturnEmptyPageWhenRssStorageIsUnavailable() {
        LinkFeedItemStore itemStore = mock(LinkFeedItemStore.class);
        LinkFeedItemQuery query = new LinkFeedItemQuery();
        when(itemStore.listRecent(any()))
            .thenThrow(new LinkFeedStorageUnavailableException("unavailable"));
        LinkFeedPublicQueryServiceImpl service = serviceWith(itemStore,
            publicQueryService(false), null);

        StepVerifier.create(service.listFeeds(null, query))
            .assertNext(page -> {
                assertThat(page.getItems()).isEmpty();
                assertThat(page.isHasNext()).isFalse();
            })
            .verifyComplete();
    }

    @Test
    void shouldRunFeedItemLookupOnBoundedElasticThread() {
        LinkFeedItemStore itemStore = mock(LinkFeedItemStore.class);
        AtomicReference<String> threadName = new AtomicReference<>();
        when(itemStore.listRecent(any())).thenAnswer(invocation -> {
            threadName.set(Thread.currentThread().getName());
            return List.of();
        });
        LinkFeedPublicQueryServiceImpl service = serviceWith(itemStore,
            publicQueryService(false), null);

        StepVerifier.create(service.listFeeds(null, new LinkFeedItemQuery()))
            .assertNext(page -> assertThat(page.getItems()).isEmpty())
            .verifyComplete();

        assertThat(threadName.get()).contains("boundedElastic");
    }

    @Test
    void shouldForceVisibleOnlyStoreQuery() {
        LinkFeedItemStore itemStore = mock(LinkFeedItemStore.class);
        when(itemStore.listRecent(any())).thenReturn(List.of());
        LinkFeedPublicQueryServiceImpl service = serviceWith(itemStore,
            publicQueryService(false), null);
        LinkFeedItemQuery requested = new LinkFeedItemQuery();
        requested.setHidden(true);

        StepVerifier.create(service.listFeeds(null, requested))
            .assertNext(page -> assertThat(page.getItems()).isEmpty())
            .verifyComplete();

        ArgumentCaptor<LinkFeedItemQuery> queryCaptor =
            ArgumentCaptor.forClass(LinkFeedItemQuery.class);
        verify(itemStore).listRecent(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getHidden()).isFalse();
        assertThat(queryCaptor.getValue().getVisibilityScope())
            .isEqualTo(LinkFeedVisibilityScope.PUBLIC_ONLY);
    }

    @Test
    void shouldReturnAccurateCursorWithPublicVisibilityScope() {
        LinkFeedItemStore itemStore = mock(LinkFeedItemStore.class);
        var first = feedItem("item-3", "link-a", "2026-05-23T12:00:00Z");
        var second = feedItem("item-2", "link-a", "2026-05-23T11:00:00Z");
        var third = feedItem("item-1", "link-a", "2026-05-23T10:00:00Z");
        when(itemStore.listRecent(any())).thenReturn(List.of(first, second, third));
        ReactivePresentationExtensionClient client =
            mock(ReactivePresentationExtensionClient.class);
        when(client.listAll(eq(Link.class), any(), any(Sort.class))).thenReturn(Flux.empty());
        LinkFeedPublicQueryServiceImpl service = serviceWith(itemStore,
            publicQueryService(false), client);
        var requested = new LinkFeedItemQuery();
        requested.setLimit(2);

        StepVerifier.create(service.listFeeds(null, requested))
            .assertNext(page -> {
                assertThat(page.getItems()).extracting(LinkFeedItemVo::getId)
                    .containsExactly("item-3", "item-2");
                assertThat(page.isHasNext()).isTrue();
                assertThat(page.getNextBeforeId()).isEqualTo("item-2");
                assertThat(page.getNextBeforePublishedAt())
                    .isEqualTo(second.getPublishedAt().toString());
            })
            .verifyComplete();

        ArgumentCaptor<LinkFeedItemQuery> queryCaptor =
            ArgumentCaptor.forClass(LinkFeedItemQuery.class);
        verify(itemStore).listRecent(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getVisibilityScope())
            .isEqualTo(LinkFeedVisibilityScope.PUBLIC_ONLY);
        assertThat(queryCaptor.getValue().getLimit()).isEqualTo(3);
        assertThat(queryCaptor.getValue().getHidden()).isFalse();
    }

    @Test
    void shouldUseActiveOnlyScopeForViewer() {
        LinkFeedItemStore itemStore = mock(LinkFeedItemStore.class);
        when(itemStore.listRecent(any())).thenReturn(List.of());
        LinkFeedPublicQueryServiceImpl service = serviceWith(itemStore,
            publicQueryService(true), null);

        StepVerifier.create(service.listFeeds(null, new LinkFeedItemQuery()))
            .assertNext(page -> assertThat(page.getItems()).isEmpty())
            .verifyComplete();

        var queryCaptor = ArgumentCaptor.forClass(LinkFeedItemQuery.class);
        verify(itemStore).listRecent(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getVisibilityScope())
            .isEqualTo(LinkFeedVisibilityScope.ACTIVE_ONLY);
    }

    @Test
    void shouldReturnEmptyPageWhenRequestedGroupIsNotVisible() {
        LinkFeedItemStore itemStore = mock(LinkFeedItemStore.class);
        LinkPublicQueryService publicQueryService = mock(LinkPublicQueryService.class);
        when(publicQueryService.listAllGroups(any())).thenReturn(Mono.just(List.of()));
        LinkFeedPublicQueryServiceImpl service = serviceWith(itemStore, publicQueryService, null);

        StepVerifier.create(service.listFeeds("private-group", new LinkFeedItemQuery()))
            .assertNext(page -> {
                assertThat(page.getItems()).isEmpty();
                assertThat(page.isHasNext()).isFalse();
            })
            .verifyComplete();

        verify(itemStore, never()).listRecent(any());
    }

    @Test
    void shouldListFeedsForVisibleGroup() {
        LinkFeedItemStore itemStore = mock(LinkFeedItemStore.class);
        LinkPublicQueryService publicQueryService = mock(LinkPublicQueryService.class);
        LinkGroupVo group = mock(LinkGroupVo.class);
        when(publicQueryService.listAllGroups(any())).thenReturn(Mono.just(List.of(group)));
        var linkOptions = ListOptions.builder().build();
        when(publicQueryService.visibleLinkOptions(any())).thenReturn(Mono.just(linkOptions));
        ReactivePresentationExtensionClient client =
            mock(ReactivePresentationExtensionClient.class);
        when(client.listAll(eq(Link.class), any(), any(Sort.class))).thenReturn(Flux.empty());
        LinkFeedPublicQueryServiceImpl service = serviceWith(itemStore, publicQueryService, client);

        StepVerifier.create(service.listFeeds("visible-group", new LinkFeedItemQuery()))
            .assertNext(page -> {
                assertThat(page.getItems()).isEmpty();
                assertThat(page.isHasNext()).isFalse();
            })
            .verifyComplete();

        verify(publicQueryService).visibleLinkOptions(any());
        verify(client).listAll(eq(Link.class), eq(linkOptions), any(Sort.class));
    }

    @Test
    void shouldNotExposeHiddenStateOnPublicItemModel() {
        assertThat(LinkFeedItemVo.class.getDeclaredFields())
            .extracting(field -> field.getName())
            .doesNotContain("hidden");
    }

    private static LinkFeedPublicQueryServiceImpl serviceWith(LinkFeedItemStore itemStore,
        LinkPublicQueryService publicQueryService,
        ReactivePresentationExtensionClient client) {
        return new LinkFeedPublicQueryServiceImpl(client, itemStore, null, publicQueryService);
    }

    private static LinkPublicQueryService publicQueryService(boolean canViewPrivate) {
        LinkPublicQueryService publicQueryService = mock(LinkPublicQueryService.class);
        when(publicQueryService.canViewPrivateLinks()).thenReturn(Mono.just(canViewPrivate));
        return publicQueryService;
    }

    private static LinkFeedItem feedItem(String id, String linkName, String publishedAt) {
        LinkFeedItem item = new LinkFeedItem();
        item.setId(id);
        item.setLinkName(linkName);
        item.setPublishedAt(Instant.parse(publishedAt));
        item.setHidden(false);
        return item;
    }
}
