import 'dotenv/config';
import fs from 'node:fs';
import path from 'node:path';
import express from 'express';
import { eq } from 'drizzle-orm';
import { createServer as createViteServer } from 'vite';
import { db } from './src/db/index.ts';
import { applications, categories } from './src/db/schema.ts';
import { ensureSeeded, publicRouter } from './src/routes/public.ts';
import { userRouter } from './src/routes/user.ts';
import { developerRouter } from './src/routes/developer.ts';
import { adminRouter } from './src/routes/admin.ts';
import { uploadsRouter } from './src/routes/uploads.ts';
import { securityHeaders } from './src/middleware/security.ts';
import multer from 'multer';

const PORT = Number(process.env['PORT'] || 3000);
const IS_PROD = process.env['NODE_ENV'] === 'production';

async function startServer() {
  const app = express();
  app.set('trust proxy', 1);
  app.use(securityHeaders);
  app.use(express.json({ limit: '4mb' }));

  app.use('/api', publicRouter);
  app.use('/api', userRouter);
  app.use('/api/uploads', uploadsRouter);
  app.use('/api/developer', developerRouter);
  app.use('/api/admin', adminRouter);

  app.use('/api', (err: unknown, _req: express.Request, res: express.Response, next: express.NextFunction) => {
    if (!err) {
      next();
      return;
    }
    if (err instanceof multer.MulterError) {
      const status = err.code === 'LIMIT_FILE_SIZE' ? 413 : 400;
      res.status(status).json({
        error:
          err.code === 'LIMIT_FILE_SIZE'
            ? 'File is too large for single-request upload.'
            : `Upload error: ${err.message}`,
      });
      return;
    }
    const msg = err instanceof Error ? err.message : 'Unexpected server error during request.';
    console.error('API Error:', err);
    res.status(500).json({ error: msg });
  });

  app.get('/robots.txt', (req, res) => {
    const baseUrl = process.env['APP_URL'] || `${req.protocol}://${req.get('host')}`;
    res.setHeader('Content-Type', 'text/plain; charset=utf-8');
    res.send(
      [
        'User-agent: *',
        'Allow: /',
        'Disallow: /api/admin/',
        `Sitemap: ${baseUrl.replace(/\/$/, '')}/sitemap.xml`,
      ].join('\n'),
    );
  });

  app.get('/sitemap.xml', async (req, res) => {
    try {
      await ensureSeeded();
      const baseUrl = (process.env['APP_URL'] || `${req.protocol}://${req.get('host')}`).replace(/\/$/, '');
      const publishedApps = await db
        .select({ slug: applications.slug, updatedAt: applications.updatedAt })
        .from(applications)
        .where(eq(applications.status, 'published'));
      const allCats = await db.select({ slug: categories.slug }).from(categories);

      const urls = [
        `<url><loc>${baseUrl}/</loc><changefreq>daily</changefreq><priority>1.0</priority></url>`,
        `<url><loc>${baseUrl}/search</loc><changefreq>daily</changefreq><priority>0.8</priority></url>`,
        `<url><loc>${baseUrl}/about</loc><changefreq>monthly</changefreq><priority>0.5</priority></url>`,
        ...allCats.map(
          (c) => `<url><loc>${baseUrl}/category/${encodeURIComponent(c.slug)}</loc><changefreq>weekly</changefreq><priority>0.7</priority></url>`,
        ),
        ...publishedApps.map(
          (a) =>
            `<url><loc>${baseUrl}/app/${encodeURIComponent(a.slug)}</loc><lastmod>${new Date(a.updatedAt).toISOString().split('T')[0]}</lastmod><changefreq>weekly</changefreq><priority>0.9</priority></url>`,
        ),
      ];

      res.setHeader('Content-Type', 'application/xml; charset=utf-8');
      res.send(
        `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${urls.join('\n')}\n</urlset>`,
      );
    } catch (error) {
      console.error('Sitemap generation error:', error);
      res.status(500).send('Unable to generate sitemap.');
    }
  });

  if (!IS_PROD) {
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(process.cwd(), 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      const indexHtml = path.join(distDir, 'index.html');
      if (fs.existsSync(indexHtml)) {
        res.sendFile(indexHtml);
      } else {
        res.status(404).send('Build output not found. Run npm run build.');
      }
    });
  }

  const server = app.listen(PORT, '0.0.0.0', () => {
    console.log(`SpiderStore server listening on http://0.0.0.0:${PORT}`);
  });
  server.requestTimeout = 0;
  server.headersTimeout = 120_000;
  server.keepAliveTimeout = 65_000;
}

startServer().catch((err) => {
  console.error('Failed to start SpiderStore server:', err);
  process.exit(1);
});
