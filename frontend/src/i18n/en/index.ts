import common from './common'
import layout from './layout'
import basic from './basic'
import ops from './ops'
import tasks from './tasks'
import backendMessages from './backend'

export type EnDictionary = Record<string, string> & { backendMessages: Record<string, string> }

const en = {
  ...common,
  ...layout,
  ...ops,
  ...tasks,
  ...basic,
  backendMessages
} as unknown as EnDictionary

export default en
