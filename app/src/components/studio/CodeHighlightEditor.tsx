import { Save } from 'lucide-react';
import { useMemo, useRef, type KeyboardEvent, type ReactNode } from 'react';

interface CodeHighlightEditorProps {
  filePath: string | null;
  content: string;
  isBinary: boolean;
  dirty: boolean;
  saving: boolean;
  autoSave: boolean;
  onAutoSaveChange: (val: boolean) => void;
  onChange: (nextContent: string) => void;
  onSave: () => void;
}

type LanguageKind = 'kotlin' | 'java' | 'xml' | 'gradle' | 'json' | 'text';

function detectLanguage(filePath: string | null): LanguageKind {
  if (!filePath) return 'text';
  const lower = filePath.toLowerCase();
  if (lower.endsWith('.kt')) return 'kotlin';
  if (lower.endsWith('.java')) return 'java';
  if (lower.endsWith('.xml') || lower.endsWith('.html') || lower.endsWith('.htm')) return 'xml';
  if (lower.endsWith('.kts') || lower.endsWith('.gradle')) return 'gradle';
  if (lower.endsWith('.json')) return 'json';
  return 'text';
}

const KEYWORDS = new Set([
  'package', 'import', 'class', 'interface', 'object', 'fun', 'val', 'var', 'private',
  'public', 'protected', 'internal', 'override', 'open', 'abstract', 'final', 'static',
  'void', 'return', 'if', 'else', 'when', 'switch', 'case', 'for', 'while', 'try',
  'catch', 'throw', 'new', 'true', 'false', 'null', 'this', 'super', 'extends',
  'implements', 'plugins', 'android', 'dependencies', 'implementation', 'defaultConfig',
  'buildTypes', 'compileOptions', 'kotlinOptions', 'namespace', 'id',
]);

function highlightLine(line: string, lang: LanguageKind, lineIdx: number): ReactNode {
  if (lang === 'xml') {
    const parts = line.split(/(<!--.*?-->|<\/?[a-zA-Z0-9:._-]+|\/?>|\s[a-zA-Z0-9:._-]+=|"(?:[^"\\]|\\.)*")/g);
    return parts.map((part, idx) => {
      if (!part) return null;
      if (part.startsWith('<!--')) {
        return <span key={`${lineIdx}-${idx}`} className="text-slate-500 italic">{part}</span>;
      }
      if (part.startsWith('<') || part === '>' || part === '/>') {
        return <span key={`${lineIdx}-${idx}`} className="text-sky-300">{part}</span>;
      }
      if (part.trimStart().endsWith('=')) {
        return <span key={`${lineIdx}-${idx}`} className="text-emerald-300">{part}</span>;
      }
      if (part.startsWith('"')) {
        return <span key={`${lineIdx}-${idx}`} className="text-amber-300">{part}</span>;
      }
      return <span key={`${lineIdx}-${idx}`} className="text-slate-200">{part}</span>;
    });
  }

  // Comment line
  const trimmed = line.trimStart();
  if (trimmed.startsWith('//') || trimmed.startsWith('#') || trimmed.startsWith('/*') || trimmed.startsWith('*')) {
    return <span className="text-slate-500 italic">{line}</span>;
  }

  const parts = line.split(/("(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|@[A-Za-z0-9_]+|\b[A-Za-z_][A-Za-z0-9_]*\b|\b\d+\b)/g);
  return parts.map((part, idx) => {
    if (!part) return null;
    if (part.startsWith('"') || part.startsWith("'")) {
      return <span key={`${lineIdx}-${idx}`} className="text-amber-300">{part}</span>;
    }
    if (part.startsWith('@')) {
      return <span key={`${lineIdx}-${idx}`} className="text-fuchsia-300">{part}</span>;
    }
    if (KEYWORDS.has(part)) {
      return <span key={`${lineIdx}-${idx}`} className="text-emerald-300 font-medium">{part}</span>;
    }
    if (/^\d+$/.test(part)) {
      return <span key={`${lineIdx}-${idx}`} className="text-sky-300">{part}</span>;
    }
    if (/^[A-Z][A-Za-z0-9_]*$/.test(part)) {
      return <span key={`${lineIdx}-${idx}`} className="text-cyan-200">{part}</span>;
    }
    return <span key={`${lineIdx}-${idx}`} className="text-slate-100">{part}</span>;
  });
}

export function CodeHighlightEditor({
  filePath,
  content,
  isBinary,
  dirty,
  saving,
  autoSave,
  onAutoSaveChange,
  onChange,
  onSave,
}: CodeHighlightEditorProps) {
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const preRef = useRef<HTMLPreElement>(null);
  const gutterRef = useRef<HTMLDivElement>(null);

  const lang = detectLanguage(filePath);
  const lines = useMemo(() => content.split('\n'), [content]);

  function handleScroll() {
    const ta = textareaRef.current;
    if (!ta) return;
    if (preRef.current) {
      preRef.current.scrollTop = ta.scrollTop;
      preRef.current.scrollLeft = ta.scrollLeft;
    }
    if (gutterRef.current) {
      gutterRef.current.scrollTop = ta.scrollTop;
    }
  }

  function insertTextAtCursor(snippet: string) {
    const ta = textareaRef.current;
    if (!ta) return;
    const start = ta.selectionStart;
    const end = ta.selectionEnd;
    const next = content.slice(0, start) + snippet + content.slice(end);
    onChange(next);
    requestAnimationFrame(() => {
      ta.focus();
      ta.selectionStart = ta.selectionEnd = start + snippet.length;
    });
  }

  function handleKeyDown(e: KeyboardEvent<HTMLTextAreaElement>) {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 's') {
      e.preventDefault();
      onSave();
      return;
    }
    if (e.key === 'Tab') {
      e.preventDefault();
      insertTextAtCursor('    ');
    }
  }

  if (!filePath) {
    return (
      <div className="flex min-h-[460px] flex-1 flex-col items-center justify-center p-8 text-center">
        <p className="text-sm font-medium text-white">Select a file from the Explorer</p>
        <p className="mt-1 max-w-sm text-xs text-slate-400">
          Open MainActivity, activity_main.xml, AndroidManifest.xml, or build.gradle.kts to edit native Android code.
        </p>
      </div>
    );
  }

  return (
    <div className="flex h-full flex-col">
      {/* Editor Header */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/10 bg-black/25 px-4 py-2.5">
        <div className="flex min-w-0 items-center gap-2">
          <span className="truncate font-mono text-xs font-medium text-slate-100">
            {filePath}
          </span>
          {dirty && (
            <span className="rounded bg-amber-500/20 px-1.5 py-0.5 text-[10px] font-medium text-amber-200">
              Unsaved
            </span>
          )}
          <span className="text-[11px] uppercase text-slate-400">
            · {lang}
          </span>
        </div>

        <div className="flex items-center gap-3">
          <label className="flex cursor-pointer items-center gap-1.5 text-xs text-slate-300">
            <input
              type="checkbox"
              checked={autoSave}
              onChange={(e) => onAutoSaveChange(e.target.checked)}
              className="h-3.5 w-3.5 rounded border-white/25 bg-black/40 accent-emerald-400"
            />
            <span>Auto-save</span>
          </label>

          <button
            type="button"
            disabled={isBinary || saving || !dirty}
            onClick={onSave}
            className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-lg px-3 py-1 text-xs font-medium text-slate-100 disabled:opacity-45"
          >
            <Save className="h-3.5 w-3.5 text-emerald-400" />
            <span>{saving ? 'Saving...' : 'Save'}</span>
          </button>
        </div>
      </div>

      {/* Mobile Quick-Symbol Toolbar */}
      {!isBinary && (
        <div className="flex flex-wrap items-center gap-1.5 border-b border-white/10 bg-black/20 px-3 py-1.5">
          {['    ', '{ }', '( )', 'val ', 'fun ', 'override ', 'R.id.'].map((sym) => (
            <button
              key={sym}
              type="button"
              onClick={() => insertTextAtCursor(sym)}
              className="rounded-md border border-white/10 bg-white/[0.05] px-2 py-0.5 font-mono text-[11px] text-slate-300 transition-colors hover:bg-white/10 hover:text-white"
            >
              {sym === '    ' ? 'Tab' : sym.trim()}
            </button>
          ))}
          <span className="ml-auto font-mono text-[11px] tabular-nums text-slate-400">
            {lines.length} lines · {content.length.toLocaleString()} chars
          </span>
        </div>
      )}

      {/* Code Surface */}
      {isBinary ? (
        <div className="flex min-h-[420px] flex-1 items-center justify-center bg-black/30 p-6 text-center">
          <div className="liquid-well rounded-xl px-5 py-4 text-xs text-slate-300">
            {content} (binary asset preserved in project build)
          </div>
        </div>
      ) : (
        <div className="relative flex min-h-[460px] flex-1 overflow-hidden bg-black/35">
          {/* Line Numbers Gutter */}
          <div
            ref={gutterRef}
            aria-hidden="true"
            className="w-12 shrink-0 select-none overflow-hidden border-r border-white/10 bg-black/30 py-3 pr-2.5 text-right font-mono text-xs leading-6 tabular-nums text-slate-500"
          >
            {lines.map((_, i) => (
              <div key={i}>{i + 1}</div>
            ))}
          </div>

          {/* Highlighted Overlay + Interactive Textarea */}
          <div className="relative flex-1 overflow-hidden">
            <pre
              ref={preRef}
              aria-hidden="true"
              className="pointer-events-none absolute inset-0 m-0 overflow-hidden whitespace-pre p-3 font-mono text-xs leading-6"
            >
              {lines.map((line, i) => (
                <div key={i}>{line.length > 0 ? highlightLine(line, lang, i) : ' '}</div>
              ))}
            </pre>

            <textarea
              ref={textareaRef}
              value={content}
              onChange={(e) => onChange(e.target.value)}
              onScroll={handleScroll}
              onKeyDown={handleKeyDown}
              spellCheck={false}
              autoCapitalize="off"
              autoComplete="off"
              autoCorrect="off"
              aria-label={`Code editor for ${filePath}`}
              className="relative z-10 h-full w-full resize-none overflow-auto whitespace-pre bg-transparent p-3 font-mono text-xs leading-6 text-transparent caret-emerald-300 focus:outline-none selection:bg-emerald-500/30"
            />
          </div>
        </div>
      )}
    </div>
  );
}
