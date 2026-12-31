package run.halo.links.finders.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Sort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ReactivePresentationExtensionClient;
import run.halo.links.extension.Link;
import run.halo.links.extension.LinkGroup;
import run.halo.links.rss.LinkFeedItemQuery;
import run.halo.links.rss.LinkFeedItemStore;
import run.halo.links.service.LinkFeedPublicQueryService;
import run.halo.links.service.LinkPublicQueryService;
import run.halo.links.vo.LinkFeedItemPageVo;

class LinkFeedFinderImplTest {

    @Test
    void shouldReturnEmptyPageWhenPublicFeedQueriesAreDisabled() {
        LinkFeedPublicQueryService service = mock(LinkFeedPublicQueryService.class);
        when(service.isPublicEnabled()).thenReturn(Mono.just(false));
        LinkFeedFinderImpl finder = new LinkFeedFinderImpl(null, service, null, null);

        StepVerifier.create(finder.list(Map.of("limit", 10)))
            .assertNext(page -> {
                assertThat(page.getItems()).isEmpty();
                assertThat(page.isHasNext()).isFalse();
            })
            .verifyComplete();

        verify(service, never()).listFeeds(nullable(String.class), any(LinkFeedItemQuery.class));
    }

    @Test
    void shouldDelegateListWhenPublicFeedQueriesAreEnabled() {
        LinkFeedPublicQueryService service = mock(LinkFeedPublicQueryService.class);
        LinkFeedItemPageVo page = new LinkFeedItemPageVo(List.of(), null, null, false);
        when(service.isPublicEnabled()).thenReturn(Mono.just(true));
        when(service.listFeeds(isNull(), any(LinkFeedItemQuery.class))).thenReturn(Mono.just(page));
        LinkFeedFinderImpl finder = new LinkFeedFinderImpl(null, service, null, null);

        StepVerifier.create(finder.list(Map.of("limit", 10)))
            .expectNext(page)
            .verifyComplete();
    }

    @Test
    void shouldDiscardHiddenFilterFromFinderParameters() {
        LinkFeedPublicQueryService service = mock(LinkFeedPublicQueryService.class);
        LinkFeedItemPageVo page = new LinkFeedItemPageVo(List.of(), null, null, false);
        when(service.isPublicEnabled()).thenReturn(Mono.just(true));
        when(service.listFeeds(isNull(), any(LinkFeedItemQuery.class))).thenReturn(Mono.just(page));
        LinkFeedFinderImpl finder = new LinkFeedFinderImpl(null, service, null, null);

        StepVerifier.create(finder.list(Map.of("limit", 10, "hidden", true)))
            .expectNext(page)
            .verifyComplete();

        ArgumentCaptor<LinkFeedItemQuery> queryCaptor =
            ArgumentCaptor.forClass(LinkFeedItemQuery.class);
        verify(service).listFeeds(isNull(), queryCaptor.capture());
        assertThat(queryCaptor.getValue().getHidden()).isFalse();
    }

    @Test
    void shouldReturnEmptyGroupsWhenPublicFeedQueriesAreDisabled() {
        LinkFeedPublicQueryService service = mock(LinkFeedPublicQueryService.class);
        when(service.isPublicEnabled()).thenReturn(Mono.just(false));
        LinkFeedFinderImpl finder = new LinkFeedFinderImpl(null, service, null, null);

        StepVerifier.create(finder.groupBy(1))
            .verifyComplete();
    }

    @Test
    void shouldUseVisibilityFilteredOptionsForFeedGroups() {
        LinkFeedPublicQueryService feedService = mock(LinkFeedPublicQueryService.class);
        when(feedService.isPublicEnabled()).thenReturn(Mono.just(true));
        LinkPublicQueryService publicQueryService = mock(LinkPublicQueryService.class);
        var groupOptions = ListOptions.builder().build();
        var linkOptions = ListOptions.builder().build();
        when(publicQueryService.visibleGroupOptions(any())).thenReturn(Mono.just(groupOptions));
        when(publicQueryService.visibleLinkOptions(any())).thenReturn(Mono.just(linkOptions));
        ReactivePresentationExtensionClient client =
            mock(ReactivePresentationExtensionClient.class);
        when(client.listAll(eq(LinkGroup.class), any(), any(Sort.class)))
            .thenReturn(Flux.empty());
        when(client.listAll(eq(Link.class), any(), any(Sort.class)))
            .thenReturn(Flux.empty());
        LinkFeedFinderImpl finder = new LinkFeedFinderImpl(client, feedService,
            mock(LinkFeedItemStore.class), publicQueryService);

        StepVerifier.create(finder.groupBy(1))
            .verifyComplete();

        ArgumentCaptor<ListOptions> groupCaptor = ArgumentCaptor.forClass(ListOptions.class);
        verify(client).listAll(eq(LinkGroup.class), groupCaptor.capture(), any(Sort.class));
        assertThat(groupCaptor.getValue()).isSameAs(groupOptions);

        ArgumentCaptor<ListOptions> linkCaptor = ArgumentCaptor.forClass(ListOptions.class);
        verify(client).listAll(eq(Link.class), linkCaptor.capture(), any(Sort.class));
        assertThat(linkCaptor.getValue()).isSameAs(linkOptions);
    }
}
