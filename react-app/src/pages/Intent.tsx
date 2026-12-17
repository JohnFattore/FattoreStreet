import { useEffect } from "react";
import { Alert, Breadcrumb, Card, Col, Row, Table } from "react-bootstrap";
import { Link, NavLink, useParams } from "react-router-dom";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import {
  IntentDoc,
  fileToRoute,
  intentDocs,
  resolveIntentFile,
} from "../functions/intentDocs";

const routeTo = (route: string) => (route ? `/intent/${route}` : "/intent");

function ancestorsOf(
  doc: IntentDoc,
  docs: Map<string, IntentDoc>,
): IntentDoc[] {
  const chain: IntentDoc[] = [];
  let parent = doc.parent;
  while (parent !== null) {
    const node = docs.get(parent);
    if (!node) break;
    chain.unshift(node);
    parent = node.parent;
  }
  return chain;
}

function TreeNav({
  route,
  docs,
}: {
  route: string;
  docs: Map<string, IntentDoc>;
}) {
  const doc = docs.get(route);
  if (!doc) return null;
  return (
    <li>
      <NavLink
        to={routeTo(route)}
        end
        className={({ isActive }) =>
          isActive ? "d-block py-1 fw-bold" : "d-block py-1"
        }
      >
        {doc.title}
      </NavLink>
      {doc.children.length > 0 && (
        <ul className="list-unstyled ps-3 mb-1">
          {doc.children.map((child) => (
            <TreeNav key={child} route={child} docs={docs} />
          ))}
        </ul>
      )}
    </li>
  );
}

export function Intent({
  docs = intentDocs,
}: {
  docs?: Map<string, IntentDoc>;
}) {
  const route = (useParams()["*"] ?? "").replace(/\/+$/, "");
  const doc = docs.get(route);

  useEffect(() => {
    window.scrollTo(0, 0);
  }, [route]);

  const root = docs.get("");

  return (
    <div className="p-3">
      <Row>
        <Col md={3} as="nav" aria-label="Intent tree" className="mb-3">
          <Card className="p-3 mx-0 text-start">
            {root && (
              <ul className="list-unstyled mb-0">
                <TreeNav route="" docs={docs} />
              </ul>
            )}
          </Card>
        </Col>
        <Col md={9}>
          {!doc ? (
            <Alert variant="warning">
              No intent node at <code>{routeTo(route)}</code>.{" "}
              <Link to="/intent">Start at the root</Link>.
            </Alert>
          ) : (
            <>
              {doc.parent !== null && (
                <Breadcrumb>
                  {ancestorsOf(doc, docs).map((node) => (
                    <Breadcrumb.Item
                      key={node.route}
                      linkAs={Link}
                      linkProps={{ to: routeTo(node.route) }}
                    >
                      {node.title}
                    </Breadcrumb.Item>
                  ))}
                  <Breadcrumb.Item active>{doc.title}</Breadcrumb.Item>
                </Breadcrumb>
              )}
              <Card className="p-4 mx-0 text-start">
                <Markdown
                  remarkPlugins={[remarkGfm]}
                  components={{
                    a: ({ href = "", children }) => {
                      const target = resolveIntentFile(doc.file, href);
                      if (target && docs.has(fileToRoute(target))) {
                        return (
                          <Link to={routeTo(fileToRoute(target))}>
                            {children}
                          </Link>
                        );
                      }
                      return (
                        <a href={href} target="_blank" rel="noreferrer">
                          {children}
                        </a>
                      );
                    },
                    table: ({ children }) => (
                      <Table bordered size="sm" responsive>
                        {children}
                      </Table>
                    ),
                  }}
                >
                  {doc.body}
                </Markdown>
              </Card>
            </>
          )}
        </Col>
      </Row>
    </div>
  );
}
