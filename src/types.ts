export type SourceStatus = 'online' | 'slow' | 'timeout' | 'testing';

export interface VideoSource {
  id: string;
  name: string;
  apiUrl: string;
  enabled: boolean;
  isMock?: boolean;
  latencyMs?: number | null;
  status?: SourceStatus;
  lastChecked?: string;
}

export interface CmsCategory {
  type_id: string;
  type_name: string;
}

export interface PlayEpisode {
  title: string;
  url: string;
  isDirectStream: boolean;
}

export interface PlayRoute {
  name: string;
  episodes: PlayEpisode[];
  isDirectStream: boolean;
}

export interface VodSummary {
  sourceId: string;
  sourceName: string;
  vodId: string;
  vodName: string;
  vodPic: string;
  vodRemarks: string;
  typeName: string;
  typeId?: string;
  vodYear: string;
  vodArea: string;
  vodScore?: string;
  vodActor?: string;
  vodDirector?: string;
  vodContent?: string;
  vodPlayFrom?: string;
  vodPlayUrl?: string;
  vodStill?: string;
  routes?: PlayRoute[];
  latencyMs?: number;
}

export interface WatchHistoryRecord {
  sourceId: string;
  sourceName: string;
  vodId: string;
  vodName: string;
  vodPic: string;
  vodStill?: string;
  episodeIndex: number;
  episodeTitle: string;
  routeIndex: number;
  positionMs: number;
  durationMs: number;
  updatedAt: number;
}

export interface FavoriteRecord {
  sourceId: string;
  sourceName: string;
  vodId: string;
  vodName: string;
  vodPic: string;
  vodRemarks: string;
  vodYear: string;
  vodScore?: string;
  savedAt: number;
}

export interface PlayerSettings {
  adFilterEnabled: boolean;
  autoPlayNext: boolean;
  defaultSpeed: number;
  skipIntroSec: number;
  skipOutroSec: number;
}

export type AppTab = 'home' | 'source-hub';
export type AppScreen =
  | { name: 'home' }
  | { name: 'search' }
  | { name: 'source-hub' }
  | { name: 'detail'; sourceId: string; vodId: string; initialEpisode?: number; initialPositionMs?: number; initialRoute?: number; openFullscreen?: boolean };
