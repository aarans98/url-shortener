export type Credentials = {
  username: string;
  password: string;
};

export type ShortLink = {
  shortUrl: string;
  actualUrl: string;
  createdAt: string;
};

export type ApiErrorItem = {
  code: string;
  entity: string;
  cause: string;
};

export type Health = {
  status: "UP" | "DEGRADED" | "DOWN";
  database: string;
  cache: string;
};
