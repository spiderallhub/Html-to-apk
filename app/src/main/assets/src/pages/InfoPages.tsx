import React, { useState } from 'react';
import { CheckCircle2 } from 'lucide-react';

export const AboutPage: React.FC = () => (
  <div className="mx-auto max-w-4xl px-4 sm:px-6 pt-8 space-y-6">
    <div className="rounded-[28px] liquid-glass p-8 space-y-4">
      <h1 className="font-display text-3xl font-bold text-slate-900 dark:text-white">
        About SpiderStore
      </h1>
      <p className="text-sm sm:text-base text-slate-600 dark:text-slate-300 leading-relaxed">
        SpiderStore is an independent Android APK marketplace built around direct package downloads, full version archives, and a distraction-free Liquid Glass interface.
      </p>
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 pt-4">
        <div className="rounded-2xl liquid-glass-subtle p-4 space-y-1.5">
          <p className="text-sm font-semibold text-slate-900 dark:text-white">Direct APK Archive</p>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            Clean APK downloads with HTTP resume support and regional edge mirrors.
          </p>
        </div>
        <div className="rounded-2xl liquid-glass-subtle p-4 space-y-1.5">
          <p className="text-sm font-semibold text-slate-900 dark:text-white">Version Rollbacks</p>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            Access historical APK builds with clear Android compatibility details.
          </p>
        </div>
        <div className="rounded-2xl liquid-glass-subtle p-4 space-y-1.5">
          <p className="text-sm font-semibold text-slate-900 dark:text-white">Developer Releases</p>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            Studio submissions reviewed by SpiderStore moderators before listing.
          </p>
        </div>
      </div>
    </div>
  </div>
);

export const ContactPage: React.FC = () => {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [subject, setSubject] = useState('');
  const [message, setMessage] = useState('');
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await fetch('/api/contact', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ name, email, subject, message }),
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json.error);
      setSent(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to submit message.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="mx-auto max-w-2xl px-4 sm:px-6 pt-8">
      <div className="rounded-[28px] liquid-glass p-8 space-y-5">
        <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
          Contact SpiderStore
        </h1>
        {sent ? (
          <div className="rounded-2xl liquid-glass-subtle p-6 text-center space-y-2">
            <CheckCircle2 className="h-8 w-8 text-emerald-500 mx-auto" />
            <p className="text-sm font-semibold text-slate-900 dark:text-white">
              Message received
            </p>
            <p className="text-xs text-slate-600 dark:text-slate-300">
              Our curation and security team will review your inquiry shortly.
            </p>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-4">
            <input
              type="text"
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Your Name"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="Email Address"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
            <input
              type="text"
              required
              value={subject}
              onChange={(e) => setSubject(e.target.value)}
              placeholder="Subject (e.g. Developer Verification, Security Report)"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
            <textarea
              rows={4}
              required
              value={message}
              onChange={(e) => setMessage(e.target.value)}
              placeholder="How can we help?"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-3 text-sm text-slate-900 dark:text-white"
            />
            {error && <p className="text-xs text-red-500">{error}</p>}
            <button
              type="submit"
              disabled={busy}
              className="rounded-xl px-5 py-2.5 text-xs font-semibold text-white liquid-glass-cta"
            >
              {busy ? 'Sending...' : 'Send Message'}
            </button>
          </form>
        )}
      </div>
    </div>
  );
};

export const PrivacyPage: React.FC = () => (
  <div className="mx-auto max-w-4xl px-4 sm:px-6 pt-8">
    <div className="rounded-[28px] liquid-glass p-8 space-y-4 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
      <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
        Privacy Policy
      </h1>
      <p>
        SpiderStore collects only the account information needed to authenticate your profile, maintain your saved applications and download history, and prevent abuse on reviews and APK uploads.
      </p>
      <p>
        Public APK downloads do not require sign-in. Download logs store anonymized mirror routing metrics and package integrity verification outcomes.
      </p>
    </div>
  </div>
);

export const TermsPage: React.FC = () => (
  <div className="mx-auto max-w-4xl px-4 sm:px-6 pt-8">
    <div className="rounded-[28px] liquid-glass p-8 space-y-4 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
      <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
        Terms &amp; Conditions
      </h1>
      <p>
        Developers submitting APK packages warrant that they hold distribution rights and that packages contain no malware, hidden payloads, or misleading permission manifests.
      </p>
      <p>
        SpiderStore administrators reserve the right to unpublish any package or suspend accounts violating security or community review standards.
      </p>
    </div>
  </div>
);
