import type { Request, Response, NextFunction } from 'express';
import type { DecodedIdToken } from 'firebase-admin/auth';
import { adminAuth } from '../lib/firebase-admin.ts';
import { getOrCreateUser } from '../db/users.ts';

export interface DbUser {
  id: number;
  uid: string;
  email: string;
  role: string;
  isBlocked: boolean;
  emailVerified: boolean;
}

export interface AuthRequest extends Request {
  firebaseUser?: DecodedIdToken;
  dbUser?: DbUser;
}

async function resolveUserFromHeader(req: AuthRequest): Promise<{ decoded: DecodedIdToken; dbUser: DbUser } | null> {
  const authHeader = req.headers.authorization;
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    return null;
  }
  const token = authHeader.slice('Bearer '.length).trim();
  if (!token) {
    return null;
  }
  const decoded = await adminAuth.verifyIdToken(token);
  const dbUser = await getOrCreateUser({
    uid: decoded.uid,
    email: decoded.email ?? '',
    displayName: decoded.name,
    avatarUrl: decoded.picture,
    emailVerified: decoded.email_verified ?? false,
  });
  return { decoded, dbUser };
}

export const optionalAuth = async (
  req: AuthRequest,
  _res: Response,
  next: NextFunction,
): Promise<void> => {
  try {
    const resolved = await resolveUserFromHeader(req);
    if (resolved && !resolved.dbUser.isBlocked) {
      req.firebaseUser = resolved.decoded;
      req.dbUser = resolved.dbUser;
    }
  } catch {
    // Optional auth ignores expired/invalid tokens for public routes
  }
  next();
};

export const requireAuth = async (
  req: AuthRequest,
  res: Response,
  next: NextFunction,
): Promise<void> => {
  try {
    const resolved = await resolveUserFromHeader(req);
    if (!resolved) {
      res.status(401).json({ error: 'Authentication required. Please sign in.' });
      return;
    }
    if (resolved.dbUser.isBlocked) {
      res.status(403).json({ error: 'Your account has been suspended by an administrator.' });
      return;
    }
    req.firebaseUser = resolved.decoded;
    req.dbUser = resolved.dbUser;
    next();
  } catch (error) {
    console.error('Auth token verification failed:', error);
    res.status(401).json({ error: 'Invalid or expired authentication session.' });
  }
};

export const requireAdmin = async (
  req: AuthRequest,
  res: Response,
  next: NextFunction,
): Promise<void> => {
  await requireAuth(req, res, () => {
    if (!req.dbUser || req.dbUser.role !== 'admin') {
      res.status(403).json({ error: 'Administrator privileges required.' });
      return;
    }
    next();
  });
};
