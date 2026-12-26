import copy from './purchase-email.json' with {type:'json'};
import {displayCode} from './purchase-code.js';

const template = `<!doctype html>
<html lang="{{lang}}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<meta name="color-scheme" content="light">
<title>{{subject}}</title>
</head>
<body style="margin:0;padding:0;background:#F3EFE6;">
<div style="max-width:520px;margin:0 auto;padding:32px 20px;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'PingFang SC','PingFang TC','Hiragino Sans','Noto Sans CJK SC',sans-serif;font-size:16px;line-height:1.7;color:#3F3C35;">
<p style="margin:0 0 24px;font-family:Georgia,'Times New Roman',serif;font-size:26px;line-height:1.2;color:#1A1A16;">Vesqen</p>
<p style="margin:0 0 16px;font-size:18px;color:#1A1A16;">{{thanks}}</p>
<p style="margin:0 0 20px;">{{unlock}}</p>
<p style="margin:0 0 20px;"><a href="{{link}}" style="display:inline-block;padding:13px 24px;border-radius:24px;background:#1A1A16;color:#FBF9F4;font-weight:600;line-height:22px;text-decoration:none;">{{button}}</a></p>
<p style="margin:0 0 16px;">{{done}}</p>
<p style="margin:0 0 24px;">{{keep}}</p>
<div style="margin:0 0 24px;padding:16px 18px;border:1px solid #D8D1C1;border-radius:10px;background:#FBF9F4;">
<p style="margin:0 0 4px;font-size:14px;color:#5E5A50;">{{codeLabel}}</p>
<p style="margin:0 0 8px;font-family:ui-monospace,Menlo,Consolas,monospace;font-size:19px;line-height:1.4;color:#1A1A16;">{{code}}</p>
<p style="margin:0;font-size:14px;">{{manual}}</p>
</div>
<p style="margin:0 0 16px;font-size:14px;">{{limit}}</p>
<p style="margin:0 0 16px;font-size:14px;">{{share}}</p>
<p style="margin:0 0 24px;font-size:14px;">{{help}}</p>
<p style="margin:0;padding-top:16px;border-top:1px solid #D8D1C1;font-size:14px;color:#5E5A50;">Sumire Studio</p>
</div>
</body>
</html>
`;

export function emailLocale(locale) {
  if (locale === 'zh-TW' || locale === 'zh-HK') return 'zh-hant';
  if (typeof locale === 'string' && locale.startsWith('zh')) return 'zh';
  if (typeof locale === 'string' && locale.startsWith('ja')) return 'ja';
  return 'en';
}

export function purchaseMessage(locale, code) {
  const c = copy[locale];
  const link = 'https://vesqen-api.sumirenokai.com/activate#' + code;
  const shown = displayCode(code);
  const fields = {...c, link, code:shown};
  const html = template.replace(/{{(\w+)}}/g, (_, key) =>
    fields[key].replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;'));
  const text = [c.thanks, c.unlock, c.button + '\n' + link, c.done, c.keep,
    [c.codeLabel, shown, c.manual].join('\n'), c.limit, c.share, c.help, 'Sumire Studio'].join('\n\n') + '\n';
  return {subject:c.subject, html, text};
}
