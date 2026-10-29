export interface Account {
  id?: string;
  balance?: number;
  createdAt?: Date;
  type?: string;
  customerId?: string;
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
