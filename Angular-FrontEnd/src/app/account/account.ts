import { Component, inject } from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {AsyncPipe, DatePipe} from '@angular/common';
import {AccountList, RequestStatus , Account} from './account.model';
import {catchError, map, Observable} from 'rxjs';

@Component({
  selector: 'app-account',
  imports: [
    AsyncPipe,
    DatePipe
  ],
  templateUrl: './account.html',
  styleUrl: './account.css',
})



export class Accounts {
 private http =inject(HttpClient);

  accounts$: Observable<AccountList> = this.http.get<Account[]>
  ('http://localhost:9999/EBANK-SERVICE/accounts')
    .pipe(
      map(resp=>{
        return {accounts: resp , errorMessage: '', status: RequestStatus.SUCCESS};
      }),
      catchError((error)=>{
        return [{accounts: [], errorMessage: error.message, status: RequestStatus.ERROR}];
      })
    );
  protected readonly RequestStatus = RequestStatus;
}
