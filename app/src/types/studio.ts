export type StudioLanguage = 'kotlin' | 'java';

export interface StudioProjectMeta {
  id: string;
  name: string;
  packageId: string;
  minSdk: number;
  language: StudioLanguage;
  versionName: string;
  versionCode: number;
  createdAt: string;
  updatedAt: string;
  lastBuildId?: string | null;
}

export interface StudioTreeNode {
  name: string;
  path: string;
  type: 'folder' | 'file';
  size?: number;
  children?: StudioTreeNode[];
}

export interface StudioFileData {
  path: string;
  content: string;
  isBinary: boolean;
  size: number;
}
