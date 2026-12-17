import { onRequest } from '../../functions/api/[[path]].js';

export default async function netlifyHandler(request) {
  const url = new URL(request.url);
  const normalizedPath = url.pathname.replace(/^\/\.netlify\/functions\/api/, '/api');
  const rewrittenUrl = new URL(normalizedPath + url.search, url.origin);
  const proxyRequest = new Request(rewrittenUrl.toString(), request);
  return onRequest({ request: proxyRequest });
}
