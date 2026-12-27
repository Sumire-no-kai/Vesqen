import {test} from 'node:test';
import assert from 'node:assert/strict';
import {Database} from './database.js';
import {querySql} from '../scripts/query.js';

test('owner queries validate all interpolated inputs and hide expired report documents',()=>{
  assert.match(querySql('daily','2026-10-04'),/daily_dimensions/);
  assert.match(querySql('reports'),/expires_at > unixepoch/);
  assert.match(querySql('report','12345678-1234-1234-1234-123456789abc'),/expires_at > unixepoch/);
  for(const input of ["2026-10-04';DELETE FROM reports;--",'2026-02-31','invalid']) assert.throws(()=>querySql('daily',input));
  assert.throws(()=>querySql('report',"' OR 1=1 --"));
  assert.throws(()=>querySql('reports','unexpected'));
  assert.match(querySql('weekly','2026-09-28'),/BETWEEN '2026-09-28' AND '2026-10-04'/);
  assert.throws(()=>querySql('weekly','2026-09-29'));
  assert.match(querySql('monthly','2026-10'),/substr\(day,1,7\)='2026-10'/);
  assert.throws(()=>querySql('monthly',"2026-10' OR 1=1 --"));
  assert.match(querySql('report-counts'),/daily_report_counts/);
  assert.match(querySql('downloads'),/FROM daily_downloads/);
  assert.throws(()=>querySql('downloads','2026-10-08'));
  assert.match(querySql('delete-report','12345678-1234-1234-1234-123456789abc'),/^DELETE FROM reports WHERE id='12345678/);
  assert.throws(()=>querySql('delete-report',"x' OR '1'='1"));
});

test('report summaries count the stored UTF-8 bytes without exposing expired rows or content',t=>{
  const db=new Database();
  t.after(()=>db.close());
  const now=db.rows('SELECT unixepoch()*1000 AS now')[0].now;
  const insert=db.prepare('INSERT INTO reports (id,received_at,expires_at,document) VALUES (?,?,?,?)');
  const expected=['Library','曲库','🎵','曲库🎵'].map((title,index)=>{
    const id=String(index);
    const document=JSON.stringify({title});
    insert.bind(id,now-index,now+60000,document).run();
    return {id,received_at:now-index,expires_at:now+60000,bytes:Buffer.byteLength(document,'utf8')};
  });
  insert.bind('expired',now,now-1,'{}').run();
  assert.equal(expected.at(-1).bytes,22);
  assert.deepEqual(db.rows(querySql('reports')),expected);
});
