import type { RssSpec, VerificationSpec } from "@/api/generated";

export interface LinkFormState {
  url: string;
  displayName: string;
  logo?: string;
  description?: string;
  groupName?: string;
  privateLink?: boolean;
  rss?: RssSpec;
  verification?: VerificationSpec;
  annotations?: Record<string, string>;
}

export interface GroupFormState {
  displayName: string;
  privateGroup?: boolean;
  annotations?: Record<string, string>;
}
