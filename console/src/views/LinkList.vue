<script lang="ts" setup>
import { linkAiApiClient } from "@/api";
import type { LinkApplication } from "@/api/generated";
import LinksCard from "@/components/LinksCard.vue";
import { runLinkVerification } from "@/composables/link-verification";
import {
  matchesLinkVerificationStatusFilter,
  type LinkVerificationStatusFilter,
} from "@/composables/link-verification-status";
import { filterGroupsByVisibility, type LinkVisibilityFilter } from "@/composables/link-visibility";
import { useLinkApplications } from "@/composables/use-link-application";
import { useLinksFetch, type GroupWithLinks } from "@/composables/use-link-fetch";
import { isCommentRecognitionUnavailable } from "@/utils/link-application-origin";
import {
  Dialog,
  IconExternalLinkLine,
  IconRefreshLine,
  VAlert,
  VButton,
  VCard,
  VEmpty,
  VFilterDropdown,
  VLoading,
  VPageHeader,
  VPageShell,
  VSpace,
} from "@halo-dev/components";
import { useQuery, useQueryClient } from "@tanstack/vue-query";
import { computed, defineAsyncComponent, ref, shallowRef } from "vue";
import RiLinksLine from "~icons/ri/links-line";
import RiPulseLine from "~icons/ri/pulse-line";

const GroupCreationModal = defineAsyncComponent(() => import("@/components/GroupCreationModal.vue"));
const GroupSortModal = defineAsyncComponent(() => import("@/components/GroupSortModal.vue"));
const LinkImportModal = defineAsyncComponent(() => import("@/components/LinkImportModal.vue"));
const LinkApplicationListModal = defineAsyncComponent(() => import("@/components/LinkApplicationListModal.vue"));
const LinkApplicationDetailModal = defineAsyncComponent(() => import("@/components/LinkApplicationDetailModal.vue"));

const { data, isLoading, isFetching, refetch } = useLinksFetch();
const { data: pendingApplicationsPage } = useLinkApplications({ page: 1, size: 1, status: "PENDING" });
const { data: aiStatus } = useQuery({
  queryKey: ["plugin:links:ai-status"],
  queryFn: async () => {
    const { data: status } = await linkAiApiClient.ai.getLinkAiFeatureStatus();
    return status;
  },
  retry: false,
});
const queryClient = useQueryClient();

const handleRouteToFront = () => {
  window.open("/links", "_blank");
};

const groupCreationModalVisible = ref(false);
const groupSortModalVisible = ref(false);
const linkImportModalVisible = ref(false);
const linkApplicationListModalVisible = ref(false);
const linkApplicationInitialStatus = shallowRef("");
const linkApplicationDetailVisible = ref(false);
const selectedApplication = ref<LinkApplication | undefined>(undefined);
const isVerifyingAllLinks = shallowRef(false);
const selectedStatusFilter = shallowRef<LinkVerificationStatusFilter>("all");
const selectedVisibilityFilter = shallowRef<LinkVisibilityFilter>("all");

const pendingCount = computed(() => pendingApplicationsPage.value?.total ?? 0);
const recognitionUnavailable = computed(() => isCommentRecognitionUnavailable(aiStatus.value));

const filteredGroups = computed(() =>
  filterGroupsByVisibility(
    filterGroupsByStatus(data.value || [], selectedStatusFilter.value),
    selectedVisibilityFilter.value,
  ),
);

function openLinkApplicationList(initialStatus = "") {
  linkApplicationInitialStatus.value = initialStatus;
  linkApplicationListModalVisible.value = true;
}

const statusFilterOptions: Array<{ label: string; value: LinkVerificationStatusFilter }> = [
  { label: "全部", value: "all" },
  { label: "访问异常的链接", value: "access-error" },
  { label: "没有反链的链接", value: "backlink-missing" },
];

const visibilityFilterOptions: Array<{ label: string; value: LinkVisibilityFilter }> = [
  { label: "全部", value: "all" },
  { label: "公开", value: "public" },
  { label: "私有", value: "private" },
];

function handleVerifyAllLinks() {
  if (isVerifyingAllLinks.value) {
    return;
  }

  Dialog.warning({
    title: "确认检测全部链接？",
    description: "系统会在后台按队列逐个检测所有链接。检测可能需要一定时间，请稍后刷新页面查看。确认继续吗？",
    confirmType: "primary",
    onConfirm: verifyAllLinks,
  });
}

async function verifyAllLinks() {
  if (isVerifyingAllLinks.value) {
    return;
  }

  isVerifyingAllLinks.value = true;
  try {
    await runLinkVerification({
      queryClient,
      showSuccess: true,
    });
  } finally {
    isVerifyingAllLinks.value = false;
  }
}

function filterGroupsByStatus(groups: GroupWithLinks[], filter: LinkVerificationStatusFilter) {
  if (filter === "all") {
    return groups;
  }

  return groups
    .map((groupWithLinks) => ({
      ...groupWithLinks,
      links: groupWithLinks.links.filter((link) => matchesLinkVerificationStatusFilter(link, filter)),
    }))
    .filter((groupWithLinks) => groupWithLinks.links.length > 0);
}
</script>
<template>
  <VPageShell>
    <template #header>
      <VPageHeader title="链接">
        <template #icon>
          <RiLinksLine />
        </template>
        <template #actions>
          <VButton @click="handleRouteToFront" size="sm" variant="ghost">
            <template #icon>
              <IconExternalLinkLine />
            </template>
            跳转到前台
          </VButton>
        </template>
      </VPageHeader>
    </template>

    <div class=":uno: flex flex-col gap-4">
      <VAlert v-if="recognitionUnavailable" title="评论友链申请自动识别当前不可用" color="warning" :closable="false">
        <template #description>
          自动识别已配置，但 AI Foundation 或所选模型当前不可用。新的评论不会补偿处理，其他链接管理功能不受影响。
        </template>
      </VAlert>

      <VAlert
        v-if="pendingCount > 0"
        :title="`有 ${pendingCount} 条待审核的友链申请`"
        color="neutral"
        :closable="false"
      >
        <template #description>
          <button @click="openLinkApplicationList('PENDING')" class=":uno: cursor-pointer hover:underline">
            查看并处理申请
          </button>
        </template>
      </VAlert>

      <VCard>
        <div class=":uno: flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
          <VSpace wrap>
            <VButton size="sm" @click="groupCreationModalVisible = true">新建分组</VButton>
            <VButton size="sm" @click="groupSortModalVisible = true">调整排序</VButton>
            <VButton size="sm" @click="linkImportModalVisible = true">批量导入</VButton>
            <VButton size="sm" @click="openLinkApplicationList()">友链申请</VButton>
            <VButton size="sm" :loading="isVerifyingAllLinks" @click="handleVerifyAllLinks">
              <template #icon>
                <RiPulseLine />
              </template>
              检测全部
            </VButton>
          </VSpace>

          <div class=":uno: flex gap-2 items-center">
            <VFilterDropdown
              v-model="selectedStatusFilter"
              label="状态"
              :options="statusFilterOptions"
              :deselectable="false"
            />

            <VFilterDropdown
              v-model="selectedVisibilityFilter"
              label="可见性"
              :options="visibilityFilterOptions"
              :deselectable="false"
            />

            <VButton size="sm" variant="ghost" shape="circle" label="刷新" :loading="isFetching" @click="refetch()">
              <template #icon>
                <IconRefreshLine />
              </template>
            </VButton>
          </div>
        </div>
      </VCard>

      <VLoading v-if="isLoading" />

      <div class=":uno: flex flex-col gap-4" v-else-if="filteredGroups.length">
        <LinksCard
          v-for="groupWithLinks in filteredGroups"
          :group-with-links="groupWithLinks"
          :key="groupWithLinks.group?.metadata.name"
        >
        </LinksCard>
      </div>
      <VCard v-else>
        <VEmpty size="sm" :show-image="false" title="暂无符合条件的链接" />
      </VCard>
    </div>
  </VPageShell>

  <GroupCreationModal v-if="groupCreationModalVisible" @close="groupCreationModalVisible = false" />
  <GroupSortModal v-if="groupSortModalVisible" @close="groupSortModalVisible = false" />
  <LinkImportModal v-if="linkImportModalVisible" @close="linkImportModalVisible = false" />
  <LinkApplicationListModal
    v-if="linkApplicationListModalVisible"
    :initial-status="linkApplicationInitialStatus"
    @close="linkApplicationListModalVisible = false"
    @view-detail="
      (app: LinkApplication) => {
        selectedApplication = app;
        linkApplicationDetailVisible = true;
      }
    "
  />
  <LinkApplicationDetailModal
    v-if="linkApplicationDetailVisible && selectedApplication"
    :application="selectedApplication"
    @close="linkApplicationDetailVisible = false"
  />
</template>
