import { Link } from 'react-router'
import { PageHeading } from '../components/PageHeading'

export function NotFoundPage() {
  return (
    <>
      <PageHeading title="Page not found" subtitle="This address does not match any screen of the console." />
      <div>
        <Link to="/" className="text-[13px] font-semibold">
          ← Back to the overview
        </Link>
      </div>
    </>
  )
}
