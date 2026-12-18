import {
  Archive,
  Edit3,
  FolderPlus,
  Hammer,
  PanelLeftClose,
  PanelLeftOpen,
  Trash2,
} from 'lucide-react';
import { useCallback, useEffect, useRef, useState } from 'react';
import type { BuildPollResult, BuildRecord } from '../../types';
import type {
  StudioFileData,
  StudioLanguage,
  StudioProjectMeta,
  StudioTreeNode,
} from '../../types/studio';
import { readApiJson } from '../../utils/http';
import { CodeHighlightEditor } from './CodeHighlightEditor';
import { CreateProjectModal } from './CreateProjectModal';
import { StudioBuildConsole } from './StudioBuildConsole';
import { StudioFileExplorer } from './StudioFileExplorer';

interface AndroidStudioWorkspaceProps {
  githubConnected: boolean;
  authHeaders: Record<string, string>;
  builds: BuildRecord[];
  activeBuildId: string | null;
  pollData: BuildPollResult | null;
  pollError: string | null;
  downloadingId: string | null;
  savingId: string | null;
  onBuildCreated: (build: BuildRecord) => void;
  onDownloadApk: (build: BuildRecord) => void;
  onToggleSave: (build: BuildRecord) => void;
}

export function AndroidStudioWorkspace({
  githubConnected,
  authHeaders,
  builds,
  activeBuildId,
  pollData,
  pollError,
  downloadingId,
  savingId,
  onBuildCreated,
  onDownloadApk,
  onToggleSave,
}: AndroidStudioWorkspaceProps) {
  const [projects, setProjects] = useState<StudioProjectMeta[]>([]);
  const [selectedProjectId, setSelectedProjectId] = useState<string | null>(null);
  const [loadingProjects, setLoadingProjects] = useState(true);
  const [createOpen, setCreateOpen] = useState(false);
  const [creating, setCreating] = useState(false);
  const [studioError, setStudioError] = useState<string | null>(null);

  const [renamingProject, setRenamingProject] = useState(false);
  const [projectNameDraft, setProjectNameDraft] = useState('');

  const [tree, setTree] = useState<StudioTreeNode[]>([]);
  const [loadingTree, setLoadingTree] = useState(false);
  const [selectedFolder, setSelectedFolder] = useState('');
  const [showExplorerMobile, setShowExplorerMobile] = useState(true);

  const [openTabs, setOpenTabs] = useState<string[]>([]);
  const [activeFilePath, setActiveFilePath] = useState<string | null>(null);
  const [fileContent, setFileContent] = useState('');
  const [savedContent, setSavedContent] = useState('');
  const [isBinary, setIsBinary] = useState(false);
  const [savingFile, setSavingFile] = useState(false);
  const [autoSave, setAutoSave] = useState(true);

  const [buildingStudio, setBuildingStudio] = useState(false);
  const [studioBuildId, setStudioBuildId] = useState<string | null>(null);
  const [consoleMessages, setConsoleMessages] = useState<string[]>([]);

  const autoSaveTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const activeProject = projects.find((p) => p.id === selectedProjectId) || null;
  const dirty = Boolean(activeFilePath && !isBinary && fileContent !== savedContent);

  const studioBuild =
    builds.find((b) => b.id === (studioBuildId || activeProject?.lastBuildId || activeBuildId)) ||
    null;

  const loadProjects = useCallback(async () => {
    setLoadingProjects(true);
    try {
      const res = await fetch('/api/studio/projects', { credentials: 'include' });
      const data = await readApiJson<{ projects?: StudioProjectMeta[] }>(res);
      const list = Array.isArray(data.projects) ? data.projects : [];
      setProjects(list);
      setSelectedProjectId((prev) => {
        if (prev && list.some((p) => p.id === prev)) return prev;
        return list[0]?.id || null;
      });
    } catch {
      // ignore
    } finally {
      setLoadingProjects(false);
    }
  }, []);

  useEffect(() => {
    loadProjects();
  }, [loadProjects]);

  const loadTree = useCallback(async (projectId: string) => {
    setLoadingTree(true);
    try {
      const res = await fetch(`/api/studio/projects/${projectId}/tree`, {
        credentials: 'include',
      });
      const data = await readApiJson<{ tree?: StudioTreeNode[]; error?: string }>(res);
      if (!res.ok) throw new Error(data.error || 'Failed to load file tree.');
      setTree(data.tree || []);
    } catch (err) {
      setStudioError(err instanceof Error ? err.message : 'Unable to load files.');
    } finally {
      setLoadingTree(false);
    }
  }, []);

  const openFile = useCallback(async (projectId: string, relPath: string) => {
    setStudioError(null);
    try {
      const res = await fetch(
        `/api/studio/projects/${projectId}/file?path=${encodeURIComponent(relPath)}`,
        { credentials: 'include' }
      );
      const data = await readApiJson<StudioFileData & { error?: string }>(res);
      if (!res.ok) throw new Error(data.error || 'Failed to open file.');
      setActiveFilePath(data.path);
      setFileContent(data.content);
      setSavedContent(data.content);
      setIsBinary(data.isBinary);
      setOpenTabs((prev) => (prev.includes(data.path) ? prev : [...prev, data.path]));
    } catch (err) {
      setStudioError(err instanceof Error ? err.message : 'Failed to open file.');
    }
  }, []);

  useEffect(() => {
    if (!selectedProjectId) {
      setTree([]);
      setOpenTabs([]);
      setActiveFilePath(null);
      return;
    }
    setOpenTabs([]);
    setActiveFilePath(null);
    setSelectedFolder('');
    loadTree(selectedProjectId);

    const proj = projects.find((p) => p.id === selectedProjectId);
    if (proj) {
      const pkgPath = proj.packageId.replace(/\./g, '/');
      const mainFile =
        proj.language === 'java'
          ? `app/src/main/java/${pkgPath}/MainActivity.java`
          : `app/src/main/java/${pkgPath}/MainActivity.kt`;
      openFile(selectedProjectId, mainFile);
      if (proj.lastBuildId) {
        setStudioBuildId(proj.lastBuildId);
      }
    }
  }, [selectedProjectId, loadTree, openFile]);

  const saveCurrentFile = useCallback(
    async (explicitPath?: string, explicitContent?: string) => {
      if (!selectedProjectId) return;
      const targetPath = explicitPath ?? activeFilePath;
      const targetContent = explicitContent ?? fileContent;
      if (!targetPath || isBinary) return;
      setSavingFile(true);
      try {
        const res = await fetch(`/api/studio/projects/${selectedProjectId}/file`, {
          method: 'PUT',
          credentials: 'include',
          headers: {
            'Content-Type': 'application/json',
            'X-Requested-With': 'CloudApkBuilder',
            ...authHeaders,
          },
          body: JSON.stringify({ path: targetPath, content: targetContent }),
        });
        const data = await readApiJson<{ saved?: boolean; error?: string }>(res);
        if (!res.ok) throw new Error(data.error || 'Failed to save file.');
        setSavedContent(targetContent);
      } catch (err) {
        setStudioError(err instanceof Error ? err.message : 'Save failed.');
      } finally {
        setSavingFile(false);
      }
    },
    [selectedProjectId, activeFilePath, fileContent, isBinary, authHeaders]
  );

  // Debounced auto-save
  useEffect(() => {
    if (!autoSave || !dirty || !activeFilePath || isBinary) return;
    if (autoSaveTimerRef.current) clearTimeout(autoSaveTimerRef.current);
    autoSaveTimerRef.current = setTimeout(() => {
      saveCurrentFile(activeFilePath, fileContent);
    }, 850);
    return () => {
      if (autoSaveTimerRef.current) clearTimeout(autoSaveTimerRef.current);
    };
  }, [autoSave, dirty, activeFilePath, fileContent, isBinary, saveCurrentFile]);

  async function handleCreateProject(input: {
    name: string;
    packageId: string;
    minSdk: number;
    language: StudioLanguage;
  }) {
    setCreating(true);
    setStudioError(null);
    try {
      const res = await fetch('/api/studio/projects', {
        method: 'POST',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
        body: JSON.stringify(input),
      });
      const data = await readApiJson<{ project?: StudioProjectMeta; error?: string }>(res);
      if (!res.ok || !data.project) {
        throw new Error(data.error || 'Failed to create project.');
      }
      setProjects((prev) => [data.project!, ...prev]);
      setSelectedProjectId(data.project.id);
      setCreateOpen(false);
      setConsoleMessages([`Created Android ${input.language} project "${data.project.name}" (${data.project.packageId})`]);
    } catch (err) {
      setStudioError(err instanceof Error ? err.message : 'Project creation failed.');
    } finally {
      setCreating(false);
    }
  }

  async function handleRenameProject() {
    if (!activeProject || !projectNameDraft.trim()) return;
    try {
      const res = await fetch(`/api/studio/projects/${activeProject.id}`, {
        method: 'PATCH',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
        body: JSON.stringify({ name: projectNameDraft.trim() }),
      });
      const data = await readApiJson<{ project?: StudioProjectMeta; error?: string }>(res);
      if (!res.ok || !data.project) throw new Error(data.error || 'Rename failed.');
      setProjects((prev) => prev.map((p) => (p.id === data.project!.id ? data.project! : p)));
      setRenamingProject(false);
    } catch (err) {
      setStudioError(err instanceof Error ? err.message : 'Rename failed.');
    }
  }

  async function handleDeleteProject() {
    if (!activeProject) return;
    try {
      const res = await fetch(`/api/studio/projects/${activeProject.id}`, {
        method: 'DELETE',
        credentials: 'include',
        headers: {
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
      });
      if (!res.ok) throw new Error('Delete failed.');
      const next = projects.filter((p) => p.id !== activeProject.id);
      setProjects(next);
      setSelectedProjectId(next[0]?.id || null);
    } catch (err) {
      setStudioError(err instanceof Error ? err.message : 'Delete project failed.');
    }
  }

  async function handleCreateFile(relPath: string) {
    if (!selectedProjectId) return;
    const starter = relPath.endsWith('.kt')
      ? `package ${activeProject?.packageId || 'com.studio.app'}\n\n// ${relPath}\n`
      : relPath.endsWith('.java')
        ? `package ${activeProject?.packageId || 'com.studio.app'};\n\n// ${relPath}\n`
        : relPath.endsWith('.xml')
          ? `<?xml version="1.0" encoding="utf-8"?>\n<resources>\n</resources>\n`
          : '';
    const res = await fetch(`/api/studio/projects/${selectedProjectId}/file`, {
      method: 'PUT',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        'X-Requested-With': 'CloudApkBuilder',
        ...authHeaders,
      },
      body: JSON.stringify({ path: relPath, content: starter }),
    });
    const data = await readApiJson<{ path?: string; error?: string }>(res);
    if (!res.ok) {
      setStudioError(data.error || 'Could not create file.');
      return;
    }
    await loadTree(selectedProjectId);
    if (data.path) await openFile(selectedProjectId, data.path);
  }

  async function handleCreateFolder(relPath: string) {
    if (!selectedProjectId) return;
    const res = await fetch(`/api/studio/projects/${selectedProjectId}/folders`, {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        'X-Requested-With': 'CloudApkBuilder',
        ...authHeaders,
      },
      body: JSON.stringify({ path: relPath }),
    });
    const data = await readApiJson<{ error?: string }>(res);
    if (!res.ok) {
      setStudioError(data.error || 'Could not create folder.');
      return;
    }
    await loadTree(selectedProjectId);
  }

  async function handleRenameEntry(oldPath: string, newPath: string) {
    if (!selectedProjectId) return;
    const res = await fetch(`/api/studio/projects/${selectedProjectId}/rename`, {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        'X-Requested-With': 'CloudApkBuilder',
        ...authHeaders,
      },
      body: JSON.stringify({ oldPath, newPath }),
    });
    const data = await readApiJson<{ path?: string; error?: string }>(res);
    if (!res.ok) {
      setStudioError(data.error || 'Rename failed.');
      return;
    }
    setOpenTabs((prev) => prev.map((t) => (t === oldPath ? newPath : t)));
    if (activeFilePath === oldPath) setActiveFilePath(newPath);
    await loadTree(selectedProjectId);
  }

  async function handleDeleteEntry(relPath: string) {
    if (!selectedProjectId) return;
    const res = await fetch(
      `/api/studio/projects/${selectedProjectId}/entry?path=${encodeURIComponent(relPath)}`,
      {
        method: 'DELETE',
        credentials: 'include',
        headers: {
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
      }
    );
    if (!res.ok) {
      setStudioError('Failed to delete entry.');
      return;
    }
    setOpenTabs((prev) => prev.filter((t) => t !== relPath && !t.startsWith(`${relPath}/`)));
    if (activeFilePath === relPath || activeFilePath?.startsWith(`${relPath}/`)) {
      setActiveFilePath(null);
      setFileContent('');
      setSavedContent('');
    }
    await loadTree(selectedProjectId);
  }

  async function handleImportFiles(targetDir: string, files: File[]) {
    if (!selectedProjectId) return;
    const formData = new FormData();
    formData.append('targetDir', targetDir);
    for (const f of files) {
      formData.append('files', f, f.name);
    }
    const res = await fetch(`/api/studio/projects/${selectedProjectId}/import`, {
      method: 'POST',
      credentials: 'include',
      headers: {
        'X-Requested-With': 'CloudApkBuilder',
        ...authHeaders,
      },
      body: formData,
    });
    const data = await readApiJson<{ importedCount?: number; error?: string }>(res);
    if (!res.ok) {
      setStudioError(data.error || 'Import failed.');
      return;
    }
    setConsoleMessages((prev) => [
      ...prev,
      `Imported ${data.importedCount || 0} file(s) into /${targetDir || 'root'}`,
    ]);
    await loadTree(selectedProjectId);
  }

  async function handleBuildStudioApk() {
    if (!activeProject || !githubConnected) return;
    setStudioError(null);
    setBuildingStudio(true);

    try {
      if (dirty && activeFilePath) {
        await saveCurrentFile(activeFilePath, fileContent);
      }

      setConsoleMessages([
        `Packaging Android Gradle project "${activeProject.name}" (${activeProject.packageId})...`,
        'Pushing project tree atomically to GitHub Actions...',
      ]);

      const res = await fetch(`/api/studio/projects/${activeProject.id}/build`, {
        method: 'POST',
        credentials: 'include',
        headers: {
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
      });
      const data = await readApiJson<{ build?: BuildRecord; fileCount?: number; error?: string }>(res);
      if (!res.ok || !data.build) {
        throw new Error(data.error || 'Failed to trigger Studio APK build.');
      }

      setStudioBuildId(data.build.id);
      onBuildCreated(data.build);
      setConsoleMessages((prev) => [
        ...prev,
        `Pushed ${data.fileCount || 0} project files -> commit ${data.build!.commitSha.slice(0, 7)}`,
        `Build ${data.build!.id} queued on GitHub Actions (ubuntu-latest / JDK 17 / Android SDK 35)`,
      ]);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Studio build failed.';
      setStudioError(msg);
      setConsoleMessages((prev) => [...prev, `ERROR: ${msg}`]);
    } finally {
      setBuildingStudio(false);
    }
  }

  return (
    <section className="space-y-6">
      {/* Studio Project Manager Toolbar */}
      <div className="liquid-glass rounded-2xl p-5">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex flex-wrap items-center gap-3">
            <div>
              <h2 className="font-display text-base font-semibold text-white">
                Android Studio
              </h2>
              <p className="text-xs text-slate-400">
                Create native Kotlin / Java Gradle projects, edit files, and compile real .apk builds.
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {projects.length > 0 && (
              <select
                aria-label="Select Android Studio project"
                value={selectedProjectId || ''}
                onChange={(e) => setSelectedProjectId(e.target.value)}
                className="liquid-well rounded-xl px-3 py-2 text-xs font-medium text-white focus:border-emerald-400/70 focus:outline-none"
              >
                {projects.map((p) => (
                  <option key={p.id} value={p.id} className="bg-slate-900">
                    {p.name} ({p.language.toUpperCase()} · {p.packageId})
                  </option>
                ))}
              </select>
            )}

            <button
              type="button"
              onClick={() => {
                setStudioError(null);
                setCreateOpen(true);
              }}
              className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium text-slate-100 whitespace-nowrap shrink-0"
            >
              <FolderPlus className="h-3.5 w-3.5 text-emerald-400" />
              <span>New Project</span>
            </button>

            {activeProject && (
              <>
                <button
                  type="button"
                  onClick={() => {
                    setProjectNameDraft(activeProject.name);
                    setRenamingProject((v) => !v);
                  }}
                  className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-medium text-slate-200 whitespace-nowrap shrink-0"
                  title="Rename Project"
                >
                  <Edit3 className="h-3.5 w-3.5" />
                  <span>Rename</span>
                </button>

                <a
                  href={`/api/studio/projects/${activeProject.id}/export-zip`}
                  className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-medium text-slate-200 whitespace-nowrap shrink-0"
                  title="Download project source as ZIP"
                >
                  <Archive className="h-3.5 w-3.5 text-sky-300" />
                  <span>Export .zip</span>
                </a>

                <button
                  type="button"
                  onClick={handleDeleteProject}
                  className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-medium text-red-300 whitespace-nowrap shrink-0"
                  title="Delete Project"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </button>

                <button
                  type="button"
                  disabled={!githubConnected || buildingStudio}
                  onClick={handleBuildStudioApk}
                  className="liquid-btn-primary inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold text-slate-950 disabled:opacity-50 whitespace-nowrap shrink-0"
                >
                  <Hammer className="h-3.5 w-3.5" />
                  <span>{buildingStudio ? 'Pushing Build...' : 'Build APK'}</span>
                </button>
              </>
            )}
          </div>
        </div>

        {renamingProject && activeProject && (
          <div className="mt-3 flex flex-wrap items-center gap-2 border-t border-white/10 pt-3">
            <input
              type="text"
              value={projectNameDraft}
              onChange={(e) => setProjectNameDraft(e.target.value)}
              className="liquid-well rounded-xl px-3 py-1.5 text-xs text-white focus:outline-none"
              placeholder="New project name"
            />
            <button
              type="button"
              onClick={handleRenameProject}
              className="liquid-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold text-slate-950"
            >
              Save Name
            </button>
            <button
              type="button"
              onClick={() => setRenamingProject(false)}
              className="text-xs text-slate-400 hover:text-white"
            >
              Cancel
            </button>
          </div>
        )}

        {studioError && (
          <div className="mt-3 rounded-xl border border-red-400/30 bg-red-500/15 px-3.5 py-2 text-xs text-red-200">
            {studioError}
          </div>
        )}

        {!githubConnected && (
          <p className="mt-3 text-xs text-amber-300">
            Connect your GitHub workspace above to compile Studio projects into real .apk files.
          </p>
        )}
      </div>

      {/* Main Studio IDE Area */}
      {loadingProjects ? (
        <div className="liquid-glass rounded-2xl p-8 text-center text-xs text-slate-400">
          Loading Android Studio projects...
        </div>
      ) : !activeProject ? (
        <div className="liquid-glass rounded-2xl px-6 py-12 text-center">
          <h3 className="font-display text-base font-semibold text-white">
            No Native Android Studio Projects Yet
          </h3>
          <p className="mx-auto mt-1.5 max-w-md text-xs leading-relaxed text-slate-400">
            Create your first Kotlin or Java Android project with Gradle, XML layouts, resources, and real cloud APK compilation.
          </p>
          <button
            type="button"
            onClick={() => setCreateOpen(true)}
            className="liquid-btn-primary mt-5 inline-flex items-center gap-2 rounded-xl px-5 py-2.5 text-xs font-semibold text-slate-950"
          >
            <FolderPlus className="h-4 w-4" />
            <span>Create Android Project</span>
          </button>
        </div>
      ) : (
        <>
          <div className="liquid-glass overflow-hidden rounded-2xl">
            {/* Open File Tabs & Mobile Explorer Toggle */}
            <div className="flex items-center gap-2 border-b border-white/10 bg-black/25 px-3 py-2">
              <button
                type="button"
                onClick={() => setShowExplorerMobile((v) => !v)}
                className="liquid-btn-secondary inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-xs text-slate-200 lg:hidden"
              >
                {showExplorerMobile ? (
                  <PanelLeftClose className="h-3.5 w-3.5" />
                ) : (
                  <PanelLeftOpen className="h-3.5 w-3.5" />
                )}
                <span>Files</span>
              </button>

              <div className="flex flex-1 items-center gap-1 overflow-x-auto">
                {openTabs.map((tabPath) => {
                  const name = tabPath.split('/').pop() || tabPath;
                  const active = tabPath === activeFilePath;
                  return (
                    <button
                      key={tabPath}
                      type="button"
                      onClick={() => openFile(activeProject.id, tabPath)}
                      className={`inline-flex items-center gap-1.5 rounded-lg px-2.5 py-1 font-mono text-[11px] transition-all whitespace-nowrap shrink-0 ${
                        active
                          ? 'liquid-segment-active text-white'
                          : 'text-slate-400 hover:bg-white/[0.05] hover:text-slate-200'
                      }`}
                    >
                      <span>{name}</span>
                      {active && dirty && (
                        <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
                      )}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="grid min-h-[540px] grid-cols-1 lg:grid-cols-12">
              {/* File & Folder Explorer */}
              <div
                className={`border-b border-white/10 lg:col-span-4 lg:border-b-0 lg:border-r xl:col-span-3 ${
                  showExplorerMobile ? 'block' : 'hidden lg:block'
                }`}
              >
                <StudioFileExplorer
                  tree={tree}
                  selectedPath={activeFilePath}
                  selectedFolder={selectedFolder}
                  loadingTree={loadingTree}
                  onSelectFile={(p) => openFile(activeProject.id, p)}
                  onSelectFolder={setSelectedFolder}
                  onCreateFile={handleCreateFile}
                  onCreateFolder={handleCreateFolder}
                  onRenameEntry={handleRenameEntry}
                  onDeleteEntry={handleDeleteEntry}
                  onImportFiles={handleImportFiles}
                />
              </div>

              {/* Syntax-Highlighted Code Editor */}
              <div className="flex flex-col lg:col-span-8 xl:col-span-9">
                <CodeHighlightEditor
                  filePath={activeFilePath}
                  content={fileContent}
                  isBinary={isBinary}
                  dirty={dirty}
                  saving={savingFile}
                  autoSave={autoSave}
                  onAutoSaveChange={setAutoSave}
                  onChange={setFileContent}
                  onSave={() => saveCurrentFile()}
                />
              </div>
            </div>
          </div>

          {/* Real Build Console & APK Output */}
          <StudioBuildConsole
            build={studioBuild}
            pollData={studioBuild?.id === activeBuildId ? pollData : null}
            pollError={studioBuild?.id === activeBuildId ? pollError : null}
            consoleMessages={consoleMessages}
            downloading={Boolean(studioBuild && downloadingId === studioBuild.id)}
            savingBuild={Boolean(studioBuild && savingId === studioBuild.id)}
            onDownloadApk={onDownloadApk}
            onToggleSave={onToggleSave}
          />
        </>
      )}

      <CreateProjectModal
        open={createOpen}
        creating={creating}
        error={studioError}
        onClose={() => setCreateOpen(false)}
        onCreate={handleCreateProject}
      />
    </section>
  );
}
