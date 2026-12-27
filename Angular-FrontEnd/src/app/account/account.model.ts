export interface Account {
  id?: string;
  balance?: number;
  createdAt?: string;
  type?: string;
  customerId?: number;
  customer?: { name?: string } | null;
}

export enum RequestStatus {
  SUCCESS = 'SUCCESS',
  ERROR = 'ERROR'
}

export interface AccountList{
  accounts: Account[],
  status : RequestStatus
  errorMessage?: string
}
