import { FormEvent, useEffect, useState } from 'react';
import { ApiError, createPost, deletePost, listPosts, login, logout, me, Post, User } from './api';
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
  const [posts, setPosts] = useState<Post[]>([]);
  const [open, setOpen] = useState<number | null>(null);
  const [error, setError] = useState('');
  const [form, setForm] = useState({ title: '', content: '' });

  // 401 이면 세션이 끝난 것이므로 로그인 화면으로 돌아간다
  const fail = (e: ApiError) => (e.status === 401 ? onSignedOut() : setError(e.message));

  const load = () => listPosts().then(setPosts).catch(fail);
  useEffect(() => { load(); }, []);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    try {
      await createPost(form);
      setForm({ title: '', content: '' });
      load();
    } catch (err) {
      fail(err as ApiError);
    }
  };

  const remove = async (id: number) => {
    setError('');
    await deletePost(id).catch(fail);
    load();
  };

  const signOut = () => logout().then(onSignedOut).catch(fail);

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

      <ul className="list">
        {posts.map((p) => (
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
    </>
  );
}
