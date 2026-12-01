import {HttpErrorResponse} from '@angular/common/http';
import {errorMessage} from './auth';
export async function readRequestPhoto(file:File):Promise<string> {
 if(file.size>2_000_000||!['image/jpeg','image/png'].includes(file.type))throw new Error('Chọn ảnh JPEG/PNG tối đa 2 MB.');
 return new Promise((resolve,reject)=>{const reader=new FileReader();reader.onerror=()=>reject(new Error('Không đọc được ảnh.'));reader.onload=()=>resolve(String(reader.result).split(',')[1]);reader.readAsDataURL(file);});
}
export function requestError(e:unknown):string{return e instanceof HttpErrorResponse?errorMessage(e):e instanceof Error?e.message:'Không xử lý được yêu cầu.';}
