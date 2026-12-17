import { initializeApp, getApps, getApp } from 'firebase/app';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  sendEmailVerification,
  sendPasswordResetEmail,
  signOut,
} from 'firebase/auth';
import firebaseConfig from '../../firebase-applet-config.json';

const app = getApps().length ? getApp() : initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const googleAuthProvider = new GoogleAuthProvider();

export const signInWithGoogle = () => signInWithPopup(auth, googleAuthProvider);
export const signInWithEmail = (email: string, password: string) =>
  signInWithEmailAndPassword(auth, email, password);
export const registerWithEmail = async (email: string, password: string) => {
  const cred = await createUserWithEmailAndPassword(auth, email, password);
  await sendEmailVerification(cred.user);
  return cred;
};
export const sendPasswordReset = (email: string) => sendPasswordResetEmail(auth, email);
export const resendVerificationEmail = async () => {
  if (auth.currentUser) {
    await sendEmailVerification(auth.currentUser);
  }
};
export const logOut = () => signOut(auth);

export async function authFetch(input: string, init: RequestInit = {}): Promise<Response> {
  await auth.authStateReady();
  const user = auth.currentUser;
  if (!user) {
    throw new Error('Please sign in to continue.');
  }
  const token = await user.getIdToken();
  const headers = new Headers(init.headers);
  headers.set('Authorization', `Bearer ${token}`);
  if (typeof init.body === 'string' && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  return fetch(input, { ...init, headers });
}

export async function optionalAuthFetch(input: string, init: RequestInit = {}): Promise<Response> {
  await auth.authStateReady();
  const user = auth.currentUser;
  const headers = new Headers(init.headers);
  if (user) {
    const token = await user.getIdToken();
    headers.set('Authorization', `Bearer ${token}`);
  }
  if (typeof init.body === 'string' && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  return fetch(input, { ...init, headers });
}

export interface UploadProgressInfo {
  percent: number;
  loadedBytes: number;
  totalBytes: number;
  stage: string;
}

export async function safeReadJson<T = Record<string, unknown>>(res: Response): Promise<T> {
  const text = await res.text();
  try {
    return JSON.parse(text) as T;
  } catch {
    if (!res.ok) {
      if (res.status === 413) {
        throw new Error('Upload failed (HTTP 413): File exceeded server request size limit.');
      }
      throw new Error(`Upload failed (HTTP ${res.status}): Server returned an invalid response.`);
    }
    throw new Error('Server returned an unexpected response.');
  }
}

function sendXhr(
  url: string,
  method: string,
  token: string,
  body: Document | XMLHttpRequestBodyInit | null,
  headers: Record<string, string>,
  onProgress?: (loaded: number, total: number) => void,
): Promise<{ status: number; text: string }> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open(method, url, true);
    xhr.setRequestHeader('Authorization', `Bearer ${token}`);
    for (const [k, v] of Object.entries(headers)) {
      xhr.setRequestHeader(k, v);
    }

    xhr.upload.onprogress = (event) => {
      if (onProgress && event.lengthComputable) {
        onProgress(event.loaded, event.total);
      }
    };

    xhr.onload = () => {
      resolve({ status: xhr.status, text: xhr.responseText || '' });
    };
    xhr.onerror = () => {
      reject(new Error('Network error while uploading file. Please check your connection and try again.'));
    };
    xhr.ontimeout = () => {
      reject(new Error('Upload timed out. Please try again.'));
    };
    xhr.onabort = () => {
      reject(new Error('Upload was cancelled.'));
    };

    xhr.send(body);
  });
}

export async function uploadApkWithProgress(
  file: File,
  onProgress: (info: UploadProgressInfo) => void,
): Promise<string> {
  await auth.authStateReady();
  const user = auth.currentUser;
  if (!user) throw new Error('Please sign in to upload files.');

  const totalBytes = file.size;
  onProgress({
    percent: 1,
    loadedBytes: 0,
    totalBytes,
    stage: 'Preparing APK upload...',
  });

  const token = await user.getIdToken();
  const initRes = await fetch('/api/uploads/init', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ fileName: file.name, fileSize: file.size }),
  });
  const initJson = await safeReadJson<{ uploadId?: string; chunkSize?: number; error?: string }>(initRes);
  if (!initRes.ok || !initJson.uploadId) {
    throw new Error(initJson.error || `Failed to start APK upload (HTTP ${initRes.status}).`);
  }

  const uploadId = initJson.uploadId;
  const chunkSize = initJson.chunkSize || 4 * 1024 * 1024;
  const totalChunks = Math.max(1, Math.ceil(totalBytes / chunkSize));

  let uploadedBeforeChunk = 0;
  for (let index = 0; index < totalChunks; index++) {
    const start = index * chunkSize;
    const end = Math.min(totalBytes, start + chunkSize);
    const slice = file.slice(start, end);
    const freshToken = await user.getIdToken();

    const chunkResp = await sendXhr(
      `/api/uploads/${encodeURIComponent(uploadId)}/chunk?index=${index}`,
      'POST',
      freshToken,
      slice,
      { 'Content-Type': 'application/octet-stream' },
      (loaded) => {
        const currentLoaded = Math.min(totalBytes, uploadedBeforeChunk + loaded);
        const pct = Math.min(96, Math.max(1, Math.round((currentLoaded / totalBytes) * 96)));
        onProgress({
          percent: pct,
          loadedBytes: currentLoaded,
          totalBytes,
          stage: `Uploading APK (${pct}%)`,
        });
      },
    );

    if (chunkResp.status < 200 || chunkResp.status >= 300) {
      let msg = `Chunk ${index + 1}/${totalChunks} failed (HTTP ${chunkResp.status}).`;
      try {
        const parsed = JSON.parse(chunkResp.text) as { error?: string };
        if (parsed.error) msg = parsed.error;
      } catch {
        // use default msg
      }
      throw new Error(msg);
    }

    uploadedBeforeChunk = end;
    const pct = Math.min(96, Math.round((uploadedBeforeChunk / totalBytes) * 96));
    onProgress({
      percent: pct,
      loadedBytes: uploadedBeforeChunk,
      totalBytes,
      stage: `Uploading APK (${pct}%)`,
    });
  }

  onProgress({
    percent: 98,
    loadedBytes: totalBytes,
    totalBytes,
    stage: 'Verifying APK...',
  });

  const completeToken = await user.getIdToken();
  const compRes = await fetch(`/api/uploads/${encodeURIComponent(uploadId)}/complete`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${completeToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ totalChunks }),
  });
  const compJson = await safeReadJson<{ ok?: boolean; error?: string }>(compRes);
  if (!compRes.ok || !compJson.ok) {
    throw new Error(compJson.error || `Failed to finalize APK upload (HTTP ${compRes.status}).`);
  }

  return uploadId;
}

export async function authPostFormWithProgress<T = Record<string, unknown>>(
  url: string,
  formData: FormData,
  onProgress?: (percent: number) => void,
): Promise<T> {
  await auth.authStateReady();
  const user = auth.currentUser;
  if (!user) throw new Error('Please sign in to continue.');
  const token = await user.getIdToken();

  const resp = await sendXhr(
    url,
    'POST',
    token,
    formData,
    {},
    (loaded, total) => {
      if (onProgress && total > 0) {
        onProgress(Math.round((loaded / total) * 100));
      }
    },
  );

  let parsed: T & { error?: string };
  try {
    parsed = JSON.parse(resp.text) as T & { error?: string };
  } catch {
    if (resp.status === 413) {
      throw new Error('Upload failed (HTTP 413): Attached images or file exceeded server size limit.');
    }
    throw new Error(`Request failed (HTTP ${resp.status}). Please try again.`);
  }

  if (resp.status < 200 || resp.status >= 300) {
    throw new Error(parsed.error || `Upload failed (HTTP ${resp.status}).`);
  }

  return parsed;
}
