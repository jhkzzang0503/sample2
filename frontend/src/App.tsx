import { FormEvent, useEffect, useState } from 'react';
import { ApiError, createPost, deletePost, listPosts, login, logout, me, PostPage, User } from './api';
import { formatDate } from './formatDate';

export default function App() {
  // undefined: 로그인 여부 확인 중 · null: 비로그인
  const [user, setUser] = useState<User | null | undefined>(undefined);
  const [error, setError] = useState('');

  useEffect(() => {
    me().then(setUser).catch((e: ApiError) => {
      setUser(null);
      if (e.status !== 401) setError(e.message);
    });
  }, []);

  return (
    <main>
      <h1>게시판</h1>
      {user === null && <Login initialError={error} onLogin={(u) => { setError(''); setUser(u); }} />}
      {user && <Board key={user.id} user={user} onSignedOut={() => setUser(null)} />}
    </main>
  );
}

function Login({ initialError, onLogin }: { initialError: string; onLogin: (user: User) => void }) {
  const [loginId, setLoginId] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(initialError);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    try {
      onLogin(await login(loginId, password));
    } catch (err) {
      setPassword('');
      setError((err as Error).message);
    }
  };

  return (
    <form onSubmit={submit} className="card">
      <input placeholder="아이디" autoComplete="username" maxLength={30} value={loginId} onChange={(e) => setLoginId(e.target.value)} />
      <input type="password" placeholder="비밀번호" autoComplete="current-password" maxLength={72} value={password} onChange={(e) => setPassword(e.target.value)} />
      <button type="submit">로그인</button>
      {error && <p className="error">{error}</p>}
    </form>
  );
}

function Board({ user, onSignedOut }: { user: User; onSignedOut: () => void }) {
  // query: 조회 조건 · result: 화면에 보이는 응답과 그때의 검색어
  const [query, setQuery] = useState({ q: '', page: 0 });
  const [result, setResult] = useState<(PostPage & { q: string }) | null>(null);
  const [keyword, setKeyword] = useState('');
  const [open, setOpen] = useState<number | null>(null);
  const [error, setError] = useState('');
  const [form, setForm] = useState({ title: '', content: '' });

  // 401 이면 세션이 끝난 것이므로 로그인 화면으로 돌아간다
  const fail = (e: ApiError) => (e.status === 401 ? onSignedOut() : setError(e.message));

  // 같은 조건이어도 새 객체를 넣으면 다시 조회한다
  const reload = () => setQuery((current) => ({ ...current }));
  useEffect(() => {
    let stale = false; // 늦게 온 이전 응답은 버린다
    listPosts(query.q, query.page)
      .then((r) => {
        if (stale) return;
        // 마지막 페이지의 글을 모두 지웠으면 앞 페이지로
        if (r.page > 0 && r.posts.length === 0) setQuery({ q: query.q, page: Math.max(r.totalPages - 1, 0) });
        else setResult({ ...r, q: query.q });
      })
      .catch((e: ApiError) => { if (!stale) fail(e); });
    return () => { stale = true; };
  }, [query]);

  const show = (q: string, page: number) => {
    setError('');
    setOpen(null);
    setQuery({ q, page });
  };

  const search = (e: FormEvent) => {
    e.preventDefault();
    show(keyword.trim(), 0);
  };

  const showAll = () => {
    setKeyword('');
    show('', 0);
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    try {
      await createPost(form);
      setForm({ title: '', content: '' });
      showAll(); // 새 글이 보이도록 검색을 풀고 첫 페이지로
    } catch (err) {
      fail(err as ApiError);
    }
  };

  const remove = async (id: number) => {
    setError('');
    await deletePost(id).catch(fail);
    reload();
  };

  const signOut = () => logout().then(onSignedOut).catch(fail);

  const items = result ? [...result.notices, ...result.posts] : [];

  return (
    <>
      <div className="user">
        <span>{user.displayName}</span>
        <button type="button" onClick={signOut}>로그아웃</button>
      </div>

      <form onSubmit={submit} className="card">
        <input placeholder="제목" maxLength={255} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />
        <textarea placeholder="내용" rows={3} maxLength={4000} value={form.content} onChange={(e) => setForm({ ...form, content: e.target.value })} />
        <button type="submit">글쓰기</button>
        {error && <p className="error">{error}</p>}
      </form>

      <form onSubmit={search} className="search" role="search">
        <input type="search" placeholder="제목 · 본문 · 작성자 검색" aria-label="검색어" maxLength={100} value={keyword} onChange={(e) => setKeyword(e.target.value)} />
        <button type="submit">검색</button>
        {result?.q && <button type="button" onClick={showAll}>전체 보기</button>}
      </form>

      {result && items.length === 0 && <p className="empty">{result.q ? '검색 결과가 없습니다' : '글이 없습니다'}</p>}

      <ul className="list">
        {items.map((p) => (
          <li key={p.id} className="card">
            <button className="title" onClick={() => setOpen(open === p.id ? null : p.id)}>{p.title}</button>
            <span className="meta" title={formatDate(p.createdAt).full}>{p.author} · {formatDate(p.createdAt).short}</span>
            {open === p.id && (
              <div className="body">
                <p>{p.content}</p>
                {p.authorId === user.id && <button className="ghost" onClick={() => remove(p.id)}>삭제</button>}
              </div>
            )}
          </li>
        ))}
      </ul>

      {result && result.totalPages > 1 && (
        <nav className="pager" aria-label="페이지">
          <button type="button" disabled={result.page === 0} onClick={() => show(result.q, result.page - 1)}>이전</button>
          <span>{result.page + 1} / {result.totalPages}</span>
          <button type="button" disabled={result.page + 1 >= result.totalPages} onClick={() => show(result.q, result.page + 1)}>다음</button>
        </nav>
      )}
    </>
  );
}
