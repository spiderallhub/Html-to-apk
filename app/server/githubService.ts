import AdmZip from 'adm-zip';
import type { ProjectFile } from './androidTemplate.ts';

const GITHUB_API = 'https://api.github.com';

export interface GitHubUser {
  login: string;
  avatar_url: string;
  name: string | null;
  html_url: string;
}

export interface GitHubRepoInfo {
  name: string;
  full_name: string;
  html_url: string;
  default_branch: string;
  private: boolean;
  createdNow: boolean;
}

export interface BuildStepInfo {
  name: string;
  status: string;
  conclusion: string | null;
  number: number;
}

export interface BuildPollResult {
  stage:
    | 'queued'
    | 'setup'
    | 'compiling'
    | 'uploading'
    | 'completed'
    | 'failed';
  runId: number | null;
  runNumber: number | null;
  runUrl: string | null;
  status: 'queued' | 'in_progress' | 'completed';
  conclusion: string | null;
  failedStep: string | null;
  failureDetails: string | null;
  steps: BuildStepInfo[];
  startedAt: string | null;
  updatedAt: string | null;
}

function ghHeaders(token: string): Record<string, string> {
  return {
    Authorization: `Bearer ${token}`,
    Accept: 'application/vnd.github+json',
    'X-GitHub-Api-Version': '2022-11-28',
    'User-Agent': 'Cloud-APK-Builder',
  };
}

async function parseGhError(res: Response): Promise<string> {
  try {
    const data = (await res.json()) as { message?: string; errors?: Array<{ message?: string }> };
    if (data?.errors && Array.isArray(data.errors) && data.errors[0]?.message) {
      return `${data.message}: ${data.errors[0].message}`;
    }
    if (data?.message) return data.message;
  } catch {
    // ignore JSON parse failure
  }
  return `GitHub API returned status ${res.status}`;
}

export async function verifyGitHubConnection(
  token: string,
  repoNameInput: string,
  ownerInput?: string
): Promise<{ user: GitHubUser; repo: GitHubRepoInfo; scopesWarning: string | null }> {
  const cleanRepo = repoNameInput.trim();
  if (!/^[a-zA-Z0-9._-]{1,100}$/.test(cleanRepo)) {
    throw new Error('Repository name can only contain letters, numbers, hyphens, underscores, and dots.');
  }

  const userRes = await fetch(`${GITHUB_API}/user`, {
    headers: ghHeaders(token),
  });

  if (!userRes.ok) {
    if (userRes.status === 401) {
      throw new Error('Invalid or expired GitHub Personal Access Token.');
    }
    throw new Error(await parseGhError(userRes));
  }

  const user = (await userRes.json()) as GitHubUser;
  const rawScopes = userRes.headers.get('x-oauth-scopes');
  let scopesWarning: string | null = null;

  if (rawScopes !== null) {
    const scopes = rawScopes
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    const hasRepo = scopes.includes('repo');
    const hasWorkflow = scopes.includes('workflow');
    if (!hasRepo || !hasWorkflow) {
      const missing: string[] = [];
      if (!hasRepo) missing.push('repo');
      if (!hasWorkflow) missing.push('workflow');
      throw new Error(
        `GitHub token is missing required scope(s): ${missing.join(', ')}. Please generate a classic PAT with both "repo" and "workflow" checked.`
      );
    }
  } else {
    scopesWarning = 'Fine-grained token detected. Ensure Contents (Read & Write) and Workflows (Read & Write) permissions are granted for the workspace repository.';
  }

  const owner = (ownerInput?.trim() || user.login).replace(/[^a-zA-Z0-9-]/g, '');
  if (!owner) {
    throw new Error('Could not resolve GitHub repository owner.');
  }

  // Check if repository exists
  const repoRes = await fetch(`${GITHUB_API}/repos/${owner}/${cleanRepo}`, {
    headers: ghHeaders(token),
  });

  if (repoRes.ok) {
    const existing = (await repoRes.json()) as {
      name: string;
      full_name: string;
      html_url: string;
      default_branch: string;
      private: boolean;
      permissions?: { push?: boolean };
    };
    if (existing.permissions && existing.permissions.push === false) {
      throw new Error(`Your token does not have push permission to ${existing.full_name}.`);
    }
    return {
      user,
      repo: {
        name: existing.name,
        full_name: existing.full_name,
        html_url: existing.html_url,
        default_branch: existing.default_branch || 'main',
        private: existing.private,
        createdNow: false,
      },
      scopesWarning,
    };
  }

  if (repoRes.status !== 404) {
    throw new Error(await parseGhError(repoRes));
  }

  // Auto-create repository if owner matches authenticated user
  if (owner.toLowerCase() !== user.login.toLowerCase()) {
    throw new Error(
      `Repository "${owner}/${cleanRepo}" does not exist or is inaccessible to "${user.login}".`
    );
  }

  const createRes = await fetch(`${GITHUB_API}/user/repos`, {
    method: 'POST',
    headers: {
      ...ghHeaders(token),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      name: cleanRepo,
      private: true,
      description: 'Reusable Android APK compilation workspace managed by Cloud APK Builder',
      auto_init: true,
    }),
  });

  if (!createRes.ok) {
    throw new Error(`Failed to create repository "${cleanRepo}": ${await parseGhError(createRes)}`);
  }

  const created = (await createRes.json()) as {
    name: string;
    full_name: string;
    html_url: string;
    default_branch: string;
    private: boolean;
  };

  return {
    user,
    repo: {
      name: created.name,
      full_name: created.full_name,
      html_url: created.html_url,
      default_branch: created.default_branch || 'main',
      private: created.private,
      createdNow: true,
    },
    scopesWarning,
  };
}

async function ensureRepoInitialized(
  token: string,
  owner: string,
  repo: string
): Promise<{ defaultBranch: string; parentCommitSha: string }> {
  const repoRes = await fetch(`${GITHUB_API}/repos/${owner}/${repo}`, {
    headers: ghHeaders(token),
  });
  if (!repoRes.ok) {
    throw new Error(`Cannot access repository ${owner}/${repo}: ${await parseGhError(repoRes)}`);
  }
  const repoInfo = (await repoRes.json()) as { default_branch?: string };
  const defaultBranch = repoInfo.default_branch || 'main';

  const refRes = await fetch(`${GITHUB_API}/repos/${owner}/${repo}/git/ref/heads/${defaultBranch}`, {
    headers: ghHeaders(token),
  });

  if (refRes.ok) {
    const refData = (await refRes.json()) as { object: { sha: string } };
    return { defaultBranch, parentCommitSha: refData.object.sha };
  }

  // Bootstrap empty repository with an initial README commit via Contents API
  const initRes = await fetch(`${GITHUB_API}/repos/${owner}/${repo}/contents/README.md`, {
    method: 'PUT',
    headers: {
      ...ghHeaders(token),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      message: 'Initialize Cloud APK Builder workspace',
      content: Buffer.from('# Cloud APK Builder Workspace\n', 'utf8').toString('base64'),
      branch: defaultBranch,
    }),
  });

  if (!initRes.ok) {
    throw new Error(`Failed to initialize empty repository: ${await parseGhError(initRes)}`);
  }

  const initData = (await initRes.json()) as { commit: { sha: string } };
  return { defaultBranch, parentCommitSha: initData.commit.sha };
}

async function createBlob(
  token: string,
  owner: string,
  repo: string,
  file: ProjectFile
): Promise<{ path: string; mode: '100644' | '100755'; type: 'blob'; sha: string }> {
  const res = await fetch(`${GITHUB_API}/repos/${owner}/${repo}/git/blobs`, {
    method: 'POST',
    headers: {
      ...ghHeaders(token),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      content: file.content.toString('base64'),
      encoding: 'base64',
    }),
  });

  if (!res.ok) {
    throw new Error(`Failed to upload ${file.path}: ${await parseGhError(res)}`);
  }

  const data = (await res.json()) as { sha: string };
  return {
    path: file.path,
    mode: file.executable ? '100755' : '100644',
    type: 'blob',
    sha: data.sha,
  };
}

export async function pushProjectAtomically(options: {
  token: string;
  owner: string;
  repo: string;
  files: ProjectFile[];
  commitMessage: string;
}): Promise<{ commitSha: string; defaultBranch: string }> {
  const { token, owner, repo, files, commitMessage } = options;

  const { defaultBranch, parentCommitSha } = await ensureRepoInitialized(token, owner, repo);

  // Upload blobs in parallel batches of 20 to stay well within GitHub rate limits and avoid proxy timeouts
  const treeEntries: Array<{ path: string; mode: '100644' | '100755'; type: 'blob'; sha: string }> = [];
  const BATCH_SIZE = 20;
  for (let i = 0; i < files.length; i += BATCH_SIZE) {
    const batch = files.slice(i, i + BATCH_SIZE);
    const uploaded = await Promise.all(
      batch.map((f) => createBlob(token, owner, repo, f))
    );
    treeEntries.push(...uploaded);
  }

  // Create a clean root tree (omitting base_tree ensures previous app files are completely replaced)
  const treeRes = await fetch(`${GITHUB_API}/repos/${owner}/${repo}/git/trees`, {
    method: 'POST',
    headers: {
      ...ghHeaders(token),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      tree: treeEntries,
    }),
  });

  if (!treeRes.ok) {
    throw new Error(`Failed to create Git tree: ${await parseGhError(treeRes)}`);
  }
  const treeData = (await treeRes.json()) as { sha: string };

  const commitRes = await fetch(`${GITHUB_API}/repos/${owner}/${repo}/git/commits`, {
    method: 'POST',
    headers: {
      ...ghHeaders(token),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      message: commitMessage,
      tree: treeData.sha,
      parents: [parentCommitSha],
    }),
  });

  if (!commitRes.ok) {
    throw new Error(`Failed to create commit: ${await parseGhError(commitRes)}`);
  }
  const commitData = (await commitRes.json()) as { sha: string };

  const updateRefRes = await fetch(
    `${GITHUB_API}/repos/${owner}/${repo}/git/refs/heads/${defaultBranch}`,
    {
      method: 'PATCH',
      headers: {
        ...ghHeaders(token),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        sha: commitData.sha,
        force: true,
      }),
    }
  );

  if (!updateRefRes.ok) {
    const msg = await parseGhError(updateRefRes);
    if (msg.toLowerCase().includes('workflow')) {
      throw new Error(
        'GitHub rejected pushing .github/workflows/build-apk.yml. Your PAT must include the "workflow" scope.'
      );
    }
    throw new Error(`Failed to push branch ref: ${msg}`);
  }

  return {
    commitSha: commitData.sha,
    defaultBranch,
  };
}

export async function pollBuildStatus(options: {
  token: string;
  owner: string;
  repo: string;
  commitSha: string;
}): Promise<BuildPollResult> {
  const { token, owner, repo, commitSha } = options;

  const runsRes = await fetch(
    `${GITHUB_API}/repos/${owner}/${repo}/actions/runs?head_sha=${encodeURIComponent(commitSha)}&per_page=5`,
    { headers: ghHeaders(token) }
  );

  if (!runsRes.ok) {
    throw new Error(`Failed to poll GitHub Actions runs: ${await parseGhError(runsRes)}`);
  }

  const runsData = (await runsRes.json()) as {
    workflow_runs: Array<{
      id: number;
      run_number: number;
      html_url: string;
      status: string;
      conclusion: string | null;
      run_started_at?: string;
      updated_at?: string;
    }>;
  };

  const run = runsData.workflow_runs?.[0];
  if (!run) {
    return {
      stage: 'queued',
      runId: null,
      runNumber: null,
      runUrl: null,
      status: 'queued',
      conclusion: null,
      failedStep: null,
      failureDetails: null,
      steps: [],
      startedAt: null,
      updatedAt: null,
    };
  }

  // Fetch job & step details
  const jobsRes = await fetch(
    `${GITHUB_API}/repos/${owner}/${repo}/actions/runs/${run.id}/jobs`,
    { headers: ghHeaders(token) }
  );

  let steps: BuildStepInfo[] = [];
  let jobId: number | null = null;
  if (jobsRes.ok) {
    const jobsData = (await jobsRes.json()) as {
      jobs: Array<{
        id?: number;
        steps?: Array<{
          name: string;
          status: string;
          conclusion: string | null;
          number: number;
        }>;
      }>;
    };
    const job = jobsData.jobs?.[0];
    jobId = job?.id ?? null;
    if (job?.steps) {
      steps = job.steps.map((s) => ({
        name: s.name,
        status: s.status,
        conclusion: s.conclusion,
        number: s.number,
      }));
    }
  }

  let failedStep: string | null = null;
  for (const s of steps) {
    if (s.conclusion === 'failure' || s.conclusion === 'timed_out') {
      failedStep = s.name;
      break;
    }
  }

  let stage: BuildPollResult['stage'] = 'queued';
  if (run.status === 'completed') {
    stage = run.conclusion === 'success' ? 'completed' : 'failed';
  } else if (run.status === 'in_progress') {
    const activeStep = steps.find((s) => s.status === 'in_progress') || steps[steps.length - 1];
    const activeName = activeStep?.name.toLowerCase() || '';
    if (activeName.includes('upload') || activeName.includes('artifact')) {
      stage = 'uploading';
    } else if (activeName.includes('build') && activeName.includes('apk')) {
      stage = 'compiling';
    } else {
      stage = 'setup';
    }
  } else {
    stage = 'queued';
  }

  let failureDetails: string | null = null;
  if (stage === 'failed' && jobId) {
    failureDetails = await fetchFailureLogExcerpt(token, owner, repo, jobId);
  }

  return {
    stage,
    runId: run.id,
    runNumber: run.run_number,
    runUrl: run.html_url,
    status: (run.status as BuildPollResult['status']) || 'queued',
    conclusion: run.conclusion,
    failedStep,
    failureDetails,
    steps,
    startedAt: run.run_started_at || null,
    updatedAt: run.updated_at || null,
  };
}

async function fetchFailureLogExcerpt(
  token: string,
  owner: string,
  repo: string,
  jobId: number
): Promise<string | null> {
  try {
    const logRes = await fetch(
      `${GITHUB_API}/repos/${owner}/${repo}/actions/jobs/${jobId}/logs`,
      { headers: ghHeaders(token), redirect: 'manual' }
    );

    let logText = '';
    if (logRes.status >= 300 && logRes.status < 400) {
      const location = logRes.headers.get('location');
      if (location) {
        const blobRes = await fetch(location);
        if (blobRes.ok) logText = await blobRes.text();
      }
    } else if (logRes.ok) {
      logText = await logRes.text();
    }

    if (!logText) return null;

    const lines = logText
      .split(/\r?\n/)
      .map((l) => l.replace(/^\d{4}-\d{2}-\d{2}T[\d:.]+Z\s*/, '').trimEnd())
      .filter((l) => l.trim().length > 0 && !l.startsWith('##['));

    const failureIdx = lines.findIndex(
      (l) =>
        l.includes('FAILURE: Build failed') ||
        l.includes('* What went wrong:') ||
        l.includes('Execution failed for task') ||
        l.includes('##[error]')
    );

    if (failureIdx >= 0) {
      return lines.slice(Math.max(0, failureIdx - 2), failureIdx + 24).join('\n');
    }

    const errorLines = lines.filter(
      (l) =>
        /\b(error:|exception|failed|could not|unresolved|not found)\b/i.test(l)
    );
    if (errorLines.length > 0) {
      return errorLines.slice(-20).join('\n');
    }

    return lines.slice(-20).join('\n');
  } catch {
    return null;
  }
}

export async function downloadAndExtractApk(options: {
  token: string;
  owner: string;
  repo: string;
  runId: number;
}): Promise<{ apkBuffer: Buffer; originalFilename: string }> {
  const { token, owner, repo, runId } = options;

  const artifactsRes = await fetch(
    `${GITHUB_API}/repos/${owner}/${repo}/actions/runs/${runId}/artifacts`,
    { headers: ghHeaders(token) }
  );

  if (!artifactsRes.ok) {
    throw new Error(`Failed to fetch workflow artifacts: ${await parseGhError(artifactsRes)}`);
  }

  const artifactsData = (await artifactsRes.json()) as {
    artifacts: Array<{
      id: number;
      name: string;
      expired: boolean;
      size_in_bytes: number;
    }>;
  };

  const artifact =
    artifactsData.artifacts.find((a) => a.name === 'app-apk' && !a.expired) ||
    artifactsData.artifacts.find((a) => !a.expired);

  if (!artifact) {
    throw new Error('No available APK artifact found for this build run (it may have expired).');
  }

  // Request artifact ZIP with manual redirect so we don't forward GitHub Bearer token to Azure Blob Storage
  const zipInitRes = await fetch(
    `${GITHUB_API}/repos/${owner}/${repo}/actions/artifacts/${artifact.id}/zip`,
    {
      headers: ghHeaders(token),
      redirect: 'manual',
    }
  );

  let zipBuffer: Buffer;
  if (zipInitRes.status >= 300 && zipInitRes.status < 400) {
    const location = zipInitRes.headers.get('location');
    if (!location) {
      throw new Error('GitHub artifact redirect missing Location header.');
    }
    const blobRes = await fetch(location);
    if (!blobRes.ok) {
      throw new Error(`Failed to download artifact archive (status ${blobRes.status}).`);
    }
    zipBuffer = Buffer.from(await blobRes.arrayBuffer());
  } else if (zipInitRes.ok) {
    zipBuffer = Buffer.from(await zipInitRes.arrayBuffer());
  } else {
    throw new Error(`Failed to download artifact archive: ${await parseGhError(zipInitRes)}`);
  }

  const artifactZip = new AdmZip(zipBuffer);
  const apkEntry = artifactZip
    .getEntries()
    .find((entry) => !entry.isDirectory && entry.entryName.toLowerCase().endsWith('.apk'));

  if (!apkEntry) {
    throw new Error('The downloaded artifact archive did not contain an .apk binary.');
  }

  return {
    apkBuffer: apkEntry.getData(),
    originalFilename: apkEntry.name,
  };
}
