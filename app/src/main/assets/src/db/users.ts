import { eq } from 'drizzle-orm';
import { db } from './index.ts';
import { profiles, users } from './schema.ts';

const INITIAL_ADMIN_EMAIL = (process.env['ADMIN_EMAIL'] || 'kishanparihar6266@gmail.com').toLowerCase();

export async function getOrCreateUser(params: {
  uid: string;
  email: string;
  displayName?: string;
  avatarUrl?: string;
  emailVerified?: boolean;
}) {
  try {
    const normalizedEmail = (params.email || '').toLowerCase();
    const isInitialAdmin = normalizedEmail !== '' && normalizedEmail === INITIAL_ADMIN_EMAIL;

    const existing = await db
      .select()
      .from(users)
      .where(eq(users.uid, params.uid))
      .limit(1);

    const resolvedRole = isInitialAdmin
      ? 'admin'
      : existing[0]?.role || 'user';

    const [upsertedUser] = await db
      .insert(users)
      .values({
        uid: params.uid,
        email: params.email,
        role: resolvedRole,
        ...(isInitialAdmin ? { isBlocked: false } : {}),
        emailVerified: params.emailVerified ?? false,
      })
      .onConflictDoUpdate({
        target: users.uid,
        set: {
          email: params.email,
          emailVerified: params.emailVerified ?? false,
          ...(isInitialAdmin ? { role: 'admin', isBlocked: false } : {}),
          updatedAt: new Date(),
        },
      })
      .returning();

    const fallbackName = params.displayName || params.email.split('@')[0] || 'SpiderStore Member';
    const [existingProfile] = await db
      .select()
      .from(profiles)
      .where(eq(profiles.userId, upsertedUser.id))
      .limit(1);

    if (!existingProfile) {
      await db
        .insert(profiles)
        .values({
          userId: upsertedUser.id,
          displayName: fallbackName,
          avatarUrl: params.avatarUrl || null,
          bio: '',
          themePreference: 'dark',
        })
        .onConflictDoNothing();
    }

    return upsertedUser;
  } catch (error) {
    console.error('Database user upsert failed:', error);
    throw new Error('Failed to synchronize user account.', { cause: error });
  }
}
