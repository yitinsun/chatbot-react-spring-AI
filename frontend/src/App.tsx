import { useEffect, useRef, useState } from 'react'
import ReactMarkdown from 'react-markdown'
import { useConversationalBot } from './hooks/useConversationalBot'
import './App.css'

function socketUrl() {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${window.location.host}/ws/chat`
}

export function App() {
  const bot = useConversationalBot(socketUrl())
  const [draft, setDraft] = useState('')
  const endRef = useRef<HTMLDivElement | null>(null)

  useEffect(() => {
    endRef.current?.scrollIntoView({ block: 'end' })
  }, [bot.messages, bot.errorMessage])

  return (
    <main className="page">
      <p className="status">
        {bot.status}
        {bot.userSpeaking ? ' · you are speaking' : ''}
      </p>
      <section className="transcript" aria-live="polite">
        {bot.messages.map((message) =>
          message.role === 'user' ? (
            <p key={message.id} className="user">
              {message.text}
            </p>
          ) : (
            <div key={message.id} className="assistant">
              <ReactMarkdown>{message.text}</ReactMarkdown>
            </div>
          ),
        )}
        {bot.errorMessage ? <p className="error">{bot.errorMessage}</p> : null}
        <div ref={endRef} />
      </section>
      <form
        className="composer"
        onSubmit={(event) => {
          event.preventDefault()
          const sent = bot.sendTextMessage(draft)
          if (sent) {
            setDraft('')
          }
        }}
      >
        <input
          aria-label="Message"
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
        />
        <button type="submit">Send</button>
        <label>
          <input
            type="checkbox"
            checked={bot.voiceReplyEnabled}
            onChange={(event) => bot.setVoiceReplyEnabled(event.target.checked)}
          />
          Voice reply
        </label>
      </form>
    </main>
  )
}
