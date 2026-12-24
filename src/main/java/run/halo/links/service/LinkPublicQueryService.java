package run.halo.links.service;

import org.springframework.data.domain.Sort;
import reactor.core.publisher.Mono;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ListResult;
import run.halo.app.extension.PageRequest;
import run.halo.links.vo.LinkGroupVo;
import run.halo.links.vo.LinkVo;
import java.util.List;

public interface LinkPublicQueryService {

    /**
     * List links with filters and pagination.
     *
     * @param options list options
     * @param page    page request
     * @return a mono of list result
     */
    Mono<ListResult<LinkVo>> listLinks(ListOptions options, PageRequest page);

    /**
     * List all links without pagination.
     *
     * @param options list options
     * @param sort    sort order
     * @return a mono of list of link vos
     */
    Mono<List<LinkVo>> listAll(ListOptions options, Sort sort);

    /**
     * List all link groups without pagination.
     *
     * @param options list options
     * @return a mono of list of link group vos
     */
    Mono<List<LinkGroupVo>> listAllGroups(ListOptions options);

    Mono<List<LinkVo>> random(Integer maxSize);

    Mono<Integer> count();

    /**
     * Whether the current user is allowed to view private links and private groups.
     *
     * @return a mono of the visibility decision
     */
    Mono<Boolean> canViewPrivateLinks();

    /**
     * Apply the current user's visibility rules to link query options.
     *
     * @param options list options to narrow
     * @return list options containing only links visible to the current user
     */
    Mono<ListOptions> visibleLinkOptions(ListOptions options);

    /**
     * Apply the current user's visibility rules to link group query options.
     *
     * @param options list options to narrow
     * @return list options containing only link groups visible to the current user
     */
    Mono<ListOptions> visibleGroupOptions(ListOptions options);
}
