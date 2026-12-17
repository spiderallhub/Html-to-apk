import React, { createContext, useCallback, useContext, useRef, useState } from 'react';
import { auth } from '../lib/firebase';

export interface DownloadTask {
  id: string;
  appId: number;
  appName: string;
  appSlug: string;
  iconUrl: string;
  versionId: number;
  versionName: string;
  mirrorCode: string;
  mirrorName: string;
  expectedSha256: string;
  receivedBytes: number;
  totalBytes: number;
  progress: number;
  status: 'downloading' | 'verifying' | 'completed' | 'failed' | 'paused';
  verifiedMatch: boolean | null;
  computedSha256?: string;
  error?: string;
}

interface DownloadContextValue {
  tasks: DownloadTask[];
  startDownload: (params: {
    appId: number;
    appName: string;
    appSlug: string;
    iconUrl: string;
    versionId: number;
    versionName: string;
    mirrorCode: string;
    mirrorName: string;
    expectedSha256: string;
    fileSizeBytes: number;
  }) => Promise<void>;
  cancelDownload: (taskId: string) => void;
  dismissTask: (taskId: string) => void;
}

const DownloadContext = createContext<DownloadContextValue | null>(null);

export const DownloadProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [tasks, setTasks] = useState<DownloadTask[]>([]);
  const controllersRef = useRef<Map<string, AbortController>>(new Map());

  const updateTask = useCallback((taskId: string, patch: Partial<DownloadTask>) => {
    setTasks((prev) => prev.map((t) => (t.id === taskId ? { ...t, ...patch } : t)));
  }, []);

  const startDownload = useCallback(
    async (params: {
      appId: number;
      appName: string;
      appSlug: string;
      iconUrl: string;
      versionId: number;
      versionName: string;
      mirrorCode: string;
      mirrorName: string;
      expectedSha256: string;
      fileSizeBytes: number;
    }) => {
      const taskId = `${params.versionId}-${Date.now()}`;
      const controller = new AbortController();
      controllersRef.current.set(taskId, controller);

      const initialTask: DownloadTask = {
        id: taskId,
        appId: params.appId,
        appName: params.appName,
        appSlug: params.appSlug,
        iconUrl: params.iconUrl,
        versionId: params.versionId,
        versionName: params.versionName,
        mirrorCode: params.mirrorCode,
        mirrorName: params.mirrorName,
        expectedSha256: params.expectedSha256,
        receivedBytes: 0,
        totalBytes: params.fileSizeBytes,
        progress: 0,
        status: 'downloading',
        verifiedMatch: null,
      };

      setTasks((prev) => [initialTask, ...prev.slice(0, 4)]);

      try {
        const headers: Record<string, string> = {};
        if (auth.currentUser) {
          const token = await auth.currentUser.getIdToken();
          headers['Authorization'] = `Bearer ${token}`;
        }

        const res = await fetch(
          `/api/versions/${params.versionId}/download?mirror=${encodeURIComponent(params.mirrorCode)}`,
          { headers, signal: controller.signal },
        );

        if (!res.ok) {
          const errPayload = await res.json().catch(() => ({ error: 'Download failed.' }));
          throw new Error(errPayload.error || `Server responded with ${res.status}`);
        }

        const contentLength = Number(res.headers.get('Content-Length') || params.fileSizeBytes || 0);
        const reader = res.body?.getReader();
        const chunks: Uint8Array[] = [];
        let received = 0;

        if (reader) {
          while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            if (value) {
              chunks.push(value);
              received += value.length;
              const pct = contentLength > 0 ? Math.min(99, Math.round((received / contentLength) * 100)) : 50;
              updateTask(taskId, {
                receivedBytes: received,
                totalBytes: contentLength || received,
                progress: pct,
              });
            }
          }
        }

        updateTask(taskId, { status: 'verifying', progress: 99 });

        const combined = new Uint8Array(received);
        let offset = 0;
        for (const chunk of chunks) {
          combined.set(chunk, offset);
          offset += chunk.length;
        }

        // Verify SHA-256 directly in browser via Web Crypto API
        let computedHex = '';
        let verifiedMatch: boolean | null = null;
        if (typeof crypto !== 'undefined' && crypto.subtle) {
          const digest = await crypto.subtle.digest('SHA-256', combined.buffer);
          computedHex = Array.from(new Uint8Array(digest))
            .map((b) => b.toString(16).padStart(2, '0'))
            .join('');
          verifiedMatch = computedHex.toLowerCase() === params.expectedSha256.toLowerCase();
        }

        if (verifiedMatch === false) {
          throw new Error('SHA-256 checksum mismatch! Download aborted for safety.');
        }

        const blob = new Blob([combined], { type: 'application/vnd.android.package-archive' });
        const blobUrl = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = blobUrl;
        anchor.download = `${params.appSlug}-v${params.versionName}.apk`;
        document.body.appendChild(anchor);
        anchor.click();
        anchor.remove();
        setTimeout(() => URL.revokeObjectURL(blobUrl), 5000);

        updateTask(taskId, {
          status: 'completed',
          progress: 100,
          verifiedMatch: verifiedMatch ?? true,
          computedSha256: computedHex,
        });
      } catch (err: unknown) {
        if (err instanceof DOMException && err.name === 'AbortError') {
          updateTask(taskId, { status: 'paused', error: 'Download cancelled by user.' });
        } else {
          updateTask(taskId, {
            status: 'failed',
            error: err instanceof Error ? err.message : 'Download failed.',
          });
        }
      } finally {
        controllersRef.current.delete(taskId);
      }
    },
    [updateTask],
  );

  const cancelDownload = useCallback((taskId: string) => {
    controllersRef.current.get(taskId)?.abort();
  }, []);

  const dismissTask = useCallback((taskId: string) => {
    controllersRef.current.get(taskId)?.abort();
    setTasks((prev) => prev.filter((t) => t.id !== taskId));
  }, []);

  return (
    <DownloadContext.Provider value={{ tasks, startDownload, cancelDownload, dismissTask }}>
      {children}
    </DownloadContext.Provider>
  );
};

export function useDownloadManager() {
  const ctx = useContext(DownloadContext);
  if (!ctx) throw new Error('useDownloadManager must be used within DownloadProvider');
  return ctx;
}
