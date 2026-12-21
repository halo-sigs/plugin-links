<script lang="ts" setup>
import { linkAiApiClient, linksConsoleApiClient } from "@/api";
import type { LinkAiFeatureStatus, LinkCommentExtractionResult, LinkGroup } from "@/api/generated";
import { useLinkGroupFetch } from "@/composables/use-group-fetch";
import type { LinkFormState } from "@/types";
import { applyLinkCommentExtraction } from "@/utils/link-comment-extraction";
import { Toast, VButton, VLoading } from "@halo-dev/components";
import { computed, nextTick, onMounted, ref, shallowRef, toRaw } from "vue";
import MdiWebRefresh from "~icons/mdi/web-refresh";
import Rss2FillIcon from "~icons/mingcute/rss-2-fill";
import RiAddLine from "~icons/ri/add-line";
import GroupCreationModal from "./GroupCreationModal.vue";
import LinkAiExtract from "./LinkAiExtract.vue";

const props = defineProps<{
  name?: string;
  mode?: "create" | "edit";
  formState?: LinkFormState;
}>();

const emit = defineEmits<{
  (event: "submit", data: LinkFormState): void;
}>();

type LinkFormData = LinkFormState & {
  privateLink: boolean;
  rss: {
    enabled: boolean;
    feedUrls: string[];
  };
  verification: {
    backlinkScanUrl: string;
  };
};

const data = ref<LinkFormData>({
  url: "",
  displayName: "",
  privateLink: false,
  rss: {
    enabled: false,
    feedUrls: [],
  },
  verification: {
    backlinkScanUrl: "",
  },
});
const rssFeedUrlsText = shallowRef("");
const aiStatus = ref<LinkAiFeatureStatus>();
const groupCreationModalVisible = shallowRef(false);
const createdGroupOption = shallowRef<{ label: string; value: string }>();
const { data: groups } = useLinkGroupFetch();

const groupOptions = computed(() => {
  const options = [
    { label: "无分组", value: "" },
    ...(groups.value || []).flatMap((group) => {
      const name = group.metadata?.name;
      if (!name) {
        return [];
      }
      return {
        label: group.spec?.displayName || name,
        value: name,
      };
    }),
  ];
  if (createdGroupOption.value && !options.some((option) => option.value === createdGroupOption.value?.value)) {
    options.push(createdGroupOption.value);
  }
  return options;
});

onMounted(() => {
  if (props.formState) {
    const formState = toRaw(props.formState);
    const feedUrls = [...(formState.rss?.feedUrls || [])];
    data.value = {
      ...formState,
      privateLink: formState.privateLink ?? false,
      rss: {
        enabled: formState.rss?.enabled ?? false,
        feedUrls,
      },
      verification: {
        backlinkScanUrl: formState.verification?.backlinkScanUrl || "",
      },
    };
    rssFeedUrlsText.value = feedUrlsToText(feedUrls);
  }
  fetchAiStatus();
});

const isFetchingLinkDetail = shallowRef(false);
const isDiscoveringFeed = shallowRef(false);

const handleGetLinkDetail = async () => {
  if (isFetchingLinkDetail.value) {
    return;
  }
  if (!data.value.url) {
    return;
  }
  isFetchingLinkDetail.value = true;
  try {
    const { data: linkDetail } = await linksConsoleApiClient.link.getLinkDetail({
      url: data.value.url,
    });

    data.value.displayName = linkDetail.title || "";
    data.value.logo = linkDetail.icon;
    data.value.description = linkDetail.description;

    Toast.info("获取链接详情成功");
  } finally {
    isFetchingLinkDetail.value = false;
  }
};

const handleDiscoverFeed = async () => {
  if (isDiscoveringFeed.value) {
    return;
  }
  if (!data.value.url) {
    return;
  }
  isDiscoveringFeed.value = true;
  try {
    const { data: result } = await linksConsoleApiClient.feed.discoverLinkFeed({
      url: data.value.url,
    });
    const discoveredFeedUrls = normalizeFeedUrls(result.feedUrls || []);
    if (discoveredFeedUrls.length) {
      data.value.rss.enabled = true;
      const feedUrls = mergeFeedUrls(parseFeedUrlsText(rssFeedUrlsText.value), discoveredFeedUrls);
      data.value.rss.feedUrls = feedUrls;
      rssFeedUrlsText.value = feedUrlsToText(feedUrls);
      Toast.success(`发现 ${discoveredFeedUrls.length} 个订阅地址`);
      return;
    }
    Toast.info("未发现订阅地址");
  } catch {
    // Halo's API interceptor shows request failure toasts.
  } finally {
    isDiscoveringFeed.value = false;
  }
};

const annotationsForm = ref();

const isNew = computed(() => (props.mode ? props.mode === "create" : !props.name));
const isAiCommentExtractionAvailable = computed(() => {
  const status = aiStatus.value;
  return (
    isNew.value &&
    status?.enabled === true &&
    status?.available === true &&
    status?.commentExtractionEnabled === true &&
    status?.commentExtractionOperational === true
  );
});

async function fetchAiStatus() {
  if (!isNew.value) {
    return;
  }
  try {
    const { data: status } = await linkAiApiClient.ai.getLinkAiFeatureStatus();
    aiStatus.value = status;
  } catch {
    // Keep the optional AI section hidden when the status endpoint is unavailable.
  }
}

function applyAiExtractedResult(result: LinkCommentExtractionResult) {
  const { warnings } = applyLinkCommentExtraction(data.value, result);
  rssFeedUrlsText.value = feedUrlsToText(data.value.rss.feedUrls);
  for (const warning of warnings) {
    Toast.warning(warning);
  }
}

function normalizeFeedUrls(feedUrls: string[]) {
  return [...new Set(feedUrls.map((feedUrl) => feedUrl.trim()).filter(Boolean))];
}

function parseFeedUrlsText(value: string) {
  return normalizeFeedUrls(value.split(/\r?\n/));
}

function feedUrlsToText(feedUrls: string[]) {
  return normalizeFeedUrls(feedUrls).join("\n");
}

function mergeFeedUrls(currentFeedUrls: string[], discoveredFeedUrls: string[]) {
  return normalizeFeedUrls([...currentFeedUrls, ...discoveredFeedUrls]);
}

function verificationSpec(backlinkScanUrl: string) {
  const normalizedBacklinkScanUrl = backlinkScanUrl.trim();
  if (!normalizedBacklinkScanUrl) {
    return undefined;
  }
  return {
    backlinkScanUrl: normalizedBacklinkScanUrl,
  };
}

async function onSubmit() {
  annotationsForm.value?.handleSubmit();
  await nextTick();

  const { customAnnotations, annotations, customFormInvalid, specFormInvalid } = annotationsForm.value || {};
  if (customFormInvalid || specFormInvalid) {
    return;
  }
  const feedUrls = parseFeedUrlsText(rssFeedUrlsText.value);
  data.value.rss.feedUrls = feedUrls;
  rssFeedUrlsText.value = feedUrlsToText(feedUrls);
  if (data.value.rss.enabled && !feedUrls.length) {
    Toast.error("请至少填写一个订阅地址");
    return;
  }

  emit("submit", {
    url: data.value.url,
    displayName: data.value.displayName,
    logo: data.value.logo,
    description: data.value.description,
    groupName: data.value.groupName || undefined,
    privateLink: data.value.privateLink || undefined,
    rss: {
      enabled: data.value.rss.enabled,
      feedUrls,
    },
    verification: verificationSpec(data.value.verification.backlinkScanUrl),
    annotations: {
      ...annotations,
      ...customAnnotations,
    },
  });
}

function handleGroupCreated(group: LinkGroup) {
  createdGroupOption.value = {
    label: group.spec.displayName,
    value: group.metadata.name,
  };
  data.value.groupName = group.metadata.name;
}
</script>
<template>
  <FormKit id="link-form" name="link-form" type="form" :config="{ validationVisibility: 'submit' }" @submit="onSubmit">
    <div>
      <template v-if="isAiCommentExtractionAvailable">
        <div class=":uno: md:grid md:grid-cols-4 md:gap-6">
          <div class=":uno: md:col-span-1">
            <div class=":uno: sticky top-0">
              <span class=":uno: text-base text-foreground font-medium"> AI 识别 </span>
            </div>
          </div>
          <div class=":uno: mt-5 md:col-span-3 md:mt-0!">
            <LinkAiExtract @extract="applyAiExtractedResult" />
          </div>
        </div>

        <div class=":uno: py-5">
          <div class=":uno: border-t border-border"></div>
        </div>
      </template>

      <div class=":uno: md:grid md:grid-cols-4 md:gap-6">
        <div class=":uno: md:col-span-1">
          <div class=":uno: sticky top-0">
            <span class=":uno: text-base text-foreground font-medium"> 常规 </span>
          </div>
        </div>
        <div class=":uno: formkit-stack mt-5 md:col-span-3 md:mt-0! divide-y divide-border">
          <FormKit type="url" name="url" v-model="data.url" validation="required" label="网站地址">
            <template #suffix>
              <button
                type="button"
                aria-label="获取网站信息"
                v-tooltip="{
                  content: '获取网站信息',
                }"
                class=":uno: group h-full flex cursor-pointer items-center border-0 bg-transparent px-3 transition-all"
                @click="handleGetLinkDetail"
              >
                <VLoading
                  v-if="isFetchingLinkDetail"
                  class=":uno: size-4 text-foreground-muted group-hover:text-foreground-secondary"
                />
                <MdiWebRefresh
                  v-else
                  class=":uno: size-4 text-foreground-muted group-hover:text-foreground-secondary"
                />
              </button>
            </template>
          </FormKit>
          <FormKit
            type="text"
            name="displayName"
            v-model="data.displayName"
            validation="required"
            label="网站名称"
          ></FormKit>
          <FormKit type="attachment" name="logo" v-model="data.logo" label="Logo"></FormKit>
          <FormKit type="select" name="groupName" v-model="data.groupName" :options="groupOptions" label="分组">
            <template #suffix>
              <button
                type="button"
                aria-label="新建分组"
                v-tooltip="{
                  content: '新建分组',
                }"
                class=":uno: group h-full flex cursor-pointer items-center border-0 bg-transparent px-3 transition-all"
                @click="groupCreationModalVisible = true"
              >
                <RiAddLine class=":uno: size-4 text-foreground-muted group-hover:text-foreground-secondary" />
              </button>
            </template>
          </FormKit>
          <FormKit type="textarea" name="description" v-model="data.description" label="描述" auto-height></FormKit>
          <FormKit
            type="checkbox"
            name="privateLink"
            v-model="data.privateLink"
            label="设为私有"
            help="私有链接及其 RSS 数据仅具有链接查看权限的用户可见，其他用户不可见"
          ></FormKit>
        </div>
      </div>

      <div class=":uno: py-5">
        <div class=":uno: border-t border-border"></div>
      </div>

      <div class=":uno: md:grid md:grid-cols-4 md:gap-6">
        <div class=":uno: md:col-span-1">
          <div class=":uno: sticky top-0">
            <span class=":uno: text-base text-foreground font-medium"> 链接检测 </span>
          </div>
        </div>
        <div class=":uno: formkit-stack mt-5 md:col-span-3 md:mt-0! divide-y divide-border">
          <FormKit
            type="url"
            name="backlinkScanUrl"
            v-model="data.verification.backlinkScanUrl"
            label="反链检测页面"
            help="填写对方固定放置本站链接的页面，留空则不检测反链"
            placeholder="https://example.com/links"
          ></FormKit>
        </div>
      </div>

      <div class=":uno: py-5">
        <div class=":uno: border-t border-border"></div>
      </div>

      <div class=":uno: md:grid md:grid-cols-4 md:gap-6">
        <div class=":uno: md:col-span-1">
          <div class=":uno: sticky top-0">
            <span class=":uno: text-base text-foreground font-medium"> RSS 订阅 </span>
          </div>
        </div>
        <div class=":uno: formkit-stack mt-5 md:col-span-3 md:mt-0! divide-y divide-border">
          <FormKit type="checkbox" name="rssEnabled" v-model="data.rss.enabled" label="启用 RSS 订阅"></FormKit>
          <FormKit
            v-if="data.rss.enabled"
            type="code"
            name="rssFeedUrlsText"
            v-model="rssFeedUrlsText"
            label="订阅地址"
            help="每行一个 RSS 或 Atom 地址"
            language="yaml"
            height="70px"
            placeholder="https://example.com/rss.xml&#10;https://example.com/atom.xml"
            :classes="{ inner: '!max-w-none' }"
          ></FormKit>
          <div v-if="data.rss.enabled">
            <VButton size="sm" @click="handleDiscoverFeed" :loading="isDiscoveringFeed">
              <template #icon>
                <Rss2FillIcon class=":uno: size-4 text-foreground-muted" />
              </template>
              发现订阅地址
            </VButton>
          </div>
        </div>
      </div>
    </div>
  </FormKit>

  <div class=":uno: py-5">
    <div class=":uno: border-t border-border"></div>
  </div>

  <div class=":uno: md:grid md:grid-cols-4 md:gap-6">
    <div class=":uno: md:col-span-1">
      <div class=":uno: sticky top-0">
        <span class=":uno: text-base text-foreground font-medium"> 元数据 </span>
      </div>
    </div>
    <div class=":uno: mt-5 md:col-span-3 md:mt-0! divide-y divide-border">
      <AnnotationsForm
        :key="name"
        ref="annotationsForm"
        :value="formState?.annotations || {}"
        kind="Link"
        group="core.halo.run"
      />
    </div>
  </div>

  <GroupCreationModal
    v-if="groupCreationModalVisible"
    @created="handleGroupCreated"
    @close="groupCreationModalVisible = false"
  />
</template>
