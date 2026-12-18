import {
  ChevronDown,
  ChevronRight,
  Edit3,
  FileCode2,
  FileJson,
  FilePlus2,
  FileText,
  Folder,
  FolderOpen,
  FolderPlus,
  Trash2,
  Upload,
} from 'lucide-react';
import { useRef, useState } from 'react';
import type { StudioTreeNode } from '../../types/studio';

interface StudioFileExplorerProps {
  tree: StudioTreeNode[];
  selectedPath: string | null;
  selectedFolder: string;
  loadingTree: boolean;
  onSelectFile: (path: string) => void;
  onSelectFolder: (folderPath: string) => void;
  onCreateFile: (path: string) => Promise<void>;
  onCreateFolder: (path: string) => Promise<void>;
  onRenameEntry: (oldPath: string, newPath: string) => Promise<void>;
  onDeleteEntry: (path: string) => Promise<void>;
  onImportFiles: (targetDir: string, files: File[]) => Promise<void>;
}

function getFileIcon(name: string) {
  const lower = name.toLowerCase();
  if (lower.endsWith('.kt') || lower.endsWith('.java')) {
    return <FileCode2 className="h-3.5 w-3.5 shrink-0 text-emerald-400" />;
  }
  if (lower.endsWith('.xml') || lower.endsWith('.html')) {
    return <FileCode2 className="h-3.5 w-3.5 shrink-0 text-sky-400" />;
  }
  if (lower.endsWith('.kts') || lower.endsWith('.gradle') || lower.endsWith('.json')) {
    return <FileJson className="h-3.5 w-3.5 shrink-0 text-amber-300" />;
  }
  return <FileText className="h-3.5 w-3.5 shrink-0 text-slate-400" />;
}

export function StudioFileExplorer({
  tree,
  selectedPath,
  selectedFolder,
  loadingTree,
  onSelectFile,
  onSelectFolder,
  onCreateFile,
  onCreateFolder,
  onRenameEntry,
  onDeleteEntry,
  onImportFiles,
}: StudioFileExplorerProps) {
  const [expanded, setExpanded] = useState<Record<string, boolean>>({
    app: true,
    'app/src': true,
    'app/src/main': true,
    'app/src/main/java': true,
    'app/src/main/res': true,
    'app/src/main/res/layout': true,
    'app/src/main/res/values': true,
  });
  const [creatingKind, setCreatingKind] = useState<'file' | 'folder' | null>(null);
  const [draftName, setDraftName] = useState('');
  const [renamingPath, setRenamingPath] = useState<string | null>(null);
  const [renameDraft, setRenameDraft] = useState('');
  const [actionBusy, setActionBusy] = useState(false);

  const importInputRef = useRef<HTMLInputElement>(null);

  function toggleExpand(folderPath: string) {
    setExpanded((prev) => ({ ...prev, [folderPath]: !prev[folderPath] }));
    onSelectFolder(folderPath);
  }

  async function submitCreate() {
    const clean = draftName.trim().replace(/^\/+|\/+$/g, '');
    if (!clean || !creatingKind) return;
    const fullPath =
      clean.includes('/') || !selectedFolder ? clean : `${selectedFolder}/${clean}`;
    setActionBusy(true);
    try {
      if (creatingKind === 'file') {
        await onCreateFile(fullPath);
      } else {
        await onCreateFolder(fullPath);
        setExpanded((prev) => ({ ...prev, [fullPath]: true }));
      }
      setCreatingKind(null);
      setDraftName('');
    } finally {
      setActionBusy(false);
    }
  }

  async function submitRename(oldPath: string) {
    const clean = renameDraft.trim().replace(/^\/+|\/+$/g, '');
    if (!clean || clean === oldPath) {
      setRenamingPath(null);
      return;
    }
    setActionBusy(true);
    try {
      await onRenameEntry(oldPath, clean);
      setRenamingPath(null);
    } finally {
      setActionBusy(false);
    }
  }

  function renderNodes(nodes: StudioTreeNode[], depth = 0) {
    return nodes.map((node) => {
      const isFolder = node.type === 'folder';
      const isOpen = Boolean(expanded[node.path]);
      const isSelected =
        (!isFolder && selectedPath === node.path) ||
        (isFolder && selectedFolder === node.path);
      const isRenaming = renamingPath === node.path;

      return (
        <div key={node.path}>
          <div
            style={{ paddingLeft: `${8 + depth * 12}px` }}
            className={`group flex items-center justify-between gap-1 rounded-lg pr-1.5 py-1 text-xs transition-colors ${
              isSelected
                ? 'bg-emerald-500/15 text-white'
                : 'text-slate-300 hover:bg-white/[0.06]'
            }`}
          >
            {isRenaming ? (
              <div className="flex flex-1 items-center gap-1 py-0.5">
                <input
                  type="text"
                  autoFocus
                  value={renameDraft}
                  onChange={(e) => setRenameDraft(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') submitRename(node.path);
                    if (e.key === 'Escape') setRenamingPath(null);
                  }}
                  className="liquid-well w-full rounded px-2 py-0.5 font-mono text-[11px] text-white focus:outline-none"
                />
                <button
                  type="button"
                  disabled={actionBusy}
                  onClick={() => submitRename(node.path)}
                  className="rounded bg-emerald-500/25 px-1.5 py-0.5 text-[10px] font-medium text-emerald-200"
                >
                  Save
                </button>
              </div>
            ) : (
              <>
                <button
                  type="button"
                  onClick={() =>
                    isFolder ? toggleExpand(node.path) : onSelectFile(node.path)
                  }
                  className="flex min-w-0 flex-1 items-center gap-1.5 text-left"
                >
                  {isFolder ? (
                    <>
                      {isOpen ? (
                        <ChevronDown className="h-3.5 w-3.5 shrink-0 text-slate-400" />
                      ) : (
                        <ChevronRight className="h-3.5 w-3.5 shrink-0 text-slate-400" />
                      )}
                      {isOpen ? (
                        <FolderOpen className="h-3.5 w-3.5 shrink-0 text-sky-300" />
                      ) : (
                        <Folder className="h-3.5 w-3.5 shrink-0 text-sky-300/80" />
                      )}
                    </>
                  ) : (
                    <>
                      <span className="w-3.5 shrink-0" />
                      {getFileIcon(node.name)}
                    </>
                  )}
                  <span className="truncate font-mono text-[11.5px]">{node.name}</span>
                </button>

                <div className="flex items-center gap-0.5 opacity-85 sm:opacity-0 sm:group-hover:opacity-100">
                  <button
                    type="button"
                    onClick={() => {
                      setRenamingPath(node.path);
                      setRenameDraft(node.path);
                    }}
                    className="rounded p-1 text-slate-400 transition-colors hover:bg-white/10 hover:text-white"
                    title="Rename"
                    aria-label={`Rename ${node.name}`}
                  >
                    <Edit3 className="h-3 w-3" />
                  </button>
                  <button
                    type="button"
                    onClick={() => onDeleteEntry(node.path)}
                    className="rounded p-1 text-slate-400 transition-colors hover:bg-white/10 hover:text-red-400"
                    title="Delete"
                    aria-label={`Delete ${node.name}`}
                  >
                    <Trash2 className="h-3 w-3" />
                  </button>
                </div>
              </>
            )}
          </div>

          {isFolder && isOpen && node.children && node.children.length > 0 && (
            <div>{renderNodes(node.children, depth + 1)}</div>
          )}
        </div>
      );
    });
  }

  return (
    <div className="flex h-full flex-col">
      {/* Explorer Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/10 px-3.5 py-2.5">
        <div>
          <span className="text-xs font-semibold text-white">Project Explorer</span>
          <p className="truncate font-mono text-[10.5px] text-slate-400">
            /{selectedFolder || 'root'}
          </p>
        </div>

        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={() => {
              setCreatingKind('file');
              setDraftName('');
            }}
            className="liquid-btn-secondary inline-flex items-center gap-1 rounded-lg px-2 py-1 text-[11px] font-medium text-slate-200"
            title="Create new file (.kt, .java, .xml, .gradle, .json, .html)"
          >
            <FilePlus2 className="h-3 w-3 text-emerald-400" />
            <span>File</span>
          </button>
          <button
            type="button"
            onClick={() => {
              setCreatingKind('folder');
              setDraftName('');
            }}
            className="liquid-btn-secondary inline-flex items-center gap-1 rounded-lg px-2 py-1 text-[11px] font-medium text-slate-200"
            title="Create new folder"
          >
            <FolderPlus className="h-3 w-3 text-sky-300" />
            <span>Folder</span>
          </button>
          <input
            ref={importInputRef}
            type="file"
            multiple
            accept="*/*"
            className="hidden"
            onChange={(e) => {
              const picked = Array.from(e.target.files || []);
              if (picked.length > 0) {
                onImportFiles(selectedFolder, picked);
              }
              e.target.value = '';
            }}
          />
          <button
            type="button"
            onClick={() => importInputRef.current?.click()}
            className="liquid-btn-secondary inline-flex items-center gap-1 rounded-lg px-2 py-1 text-[11px] font-medium text-slate-200"
            title="Import files or .zip archive"
          >
            <Upload className="h-3 w-3 text-amber-300" />
            <span>Import</span>
          </button>
        </div>
      </div>

      {/* Inline New File / Folder Input */}
      {creatingKind && (
        <div className="border-b border-white/10 bg-black/25 p-2.5">
          <p className="mb-1.5 text-[11px] text-slate-300">
            New {creatingKind === 'file' ? 'File' : 'Folder'} inside{' '}
            <span className="font-mono text-emerald-300">/{selectedFolder || 'root'}</span>
          </p>
          <div className="flex items-center gap-1.5">
            <input
              type="text"
              autoFocus
              value={draftName}
              onChange={(e) => setDraftName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') submitCreate();
                if (e.key === 'Escape') setCreatingKind(null);
              }}
              placeholder={creatingKind === 'file' ? 'Utils.kt' : 'utils'}
              className="liquid-well w-full rounded-lg px-2.5 py-1.5 font-mono text-xs text-white placeholder-slate-500 focus:outline-none"
            />
            <button
              type="button"
              disabled={actionBusy}
              onClick={submitCreate}
              className="liquid-btn-primary rounded-lg px-2.5 py-1.5 text-xs font-semibold text-slate-950"
            >
              Add
            </button>
            <button
              type="button"
              onClick={() => setCreatingKind(null)}
              className="rounded-lg px-2 py-1.5 text-xs text-slate-400 hover:text-white"
            >
              Cancel
            </button>
          </div>
        </div>
      )}

      {/* Root select + Tree */}
      <div className="flex-1 overflow-y-auto p-2">
        <button
          type="button"
          onClick={() => onSelectFolder('')}
          className={`mb-1 flex w-full items-center gap-1.5 rounded-lg px-2 py-1 text-left font-mono text-[11px] transition-colors ${
            selectedFolder === ''
              ? 'bg-white/10 text-white'
              : 'text-slate-400 hover:bg-white/[0.05]'
          }`}
        >
          <FolderOpen className="h-3.5 w-3.5 text-emerald-400" />
          <span>project-root/</span>
        </button>

        {loadingTree ? (
          <p className="px-2 py-4 text-xs text-slate-400">Loading project tree...</p>
        ) : tree.length === 0 ? (
          <p className="px-2 py-4 text-xs text-slate-400">Project has no files yet.</p>
        ) : (
          renderNodes(tree)
        )}
      </div>
    </div>
  );
}
