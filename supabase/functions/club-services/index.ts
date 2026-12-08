import nodemailer from 'npm:nodemailer@10.1.0';
import {Buffer} from 'node:buffer';
import {billKey,receiptHtml,receiptLines,receiptNumber,type Bill} from './receipt.ts';
import {logoBase64,logoCid} from './brand.ts';
import {receiptPdf} from './pdf.ts';
const env=(name:string)=>Deno.env.get(name)??'';
const url=env('SUPABASE_URL');
function serverKey(name:string,fallback:string):string{try{return JSON.parse(env(name)).default||env(fallback);}catch{return env(fallback);}}
const admin=serverKey('SUPABASE_SECRET_KEYS','SUPABASE_SERVICE_ROLE_KEY');
const anon=serverKey('SUPABASE_PUBLISHABLE_KEYS','SUPABASE_ANON_KEY');
async function rpc(name:string,body:unknown,key:string,session=''){const res=await fetch(url+'/rest/v1/rpc/'+name,{method:'POST',headers:{apikey:key,...(session?{'X-CTFLY-Session':session}:{}),...(key.startsWith('eyJ')?{Authorization:'Bearer '+key}:{}),'Content-Type':'application/json'},body:JSON.stringify(body),signal:AbortSignal.timeout(15000)});const data=await res.json();if(!res.ok)throw Error(data.message??'Request failed');return data;}
const json=(data:unknown,status=200)=>new Response(JSON.stringify(data),{status,headers:{'Content-Type':'application/json'}});
async function dispatch(secret:string){
 const smtpUser=env('SMTP_USER'),smtpPassword=env('SMTP_APP_PASSWORD').replace(/\s/g,''),resend=env('RESEND_API_KEY'),from=env('RECEIPT_FROM');
 const useResend=Boolean(resend&&from);const configured=useResend||Boolean(smtpUser&&smtpPassword);
 const worker=(op:string,data:unknown={})=>rpc('ctfly_receipt_worker',{p_secret:secret,p_operation:op,p_data:data},admin);
 await worker('configure',{configured});if(!configured)return {configured:false,processed:0};
 const jobs=await worker('claim') as {bill:Bill;email:string}[];let processed=0;
 for(const job of jobs){
  let sending=false;
  try {
   if(!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(job.email))throw Error('Recipient unavailable');
   // A receipt is sent only when its detailed PDF is ready; generation failures can be retried.
   const pdf=await receiptPdf(job.bill);
   const subject='CTFLY receipt '+receiptNumber(job.bill);
   const html=receiptHtml(job.bill),text=receiptLines(job.bill).join('\n');let providerId='';
   const receiptId=billKey(job.bill);
   if(useResend){
    sending=true;
    const res=await fetch('https://api.resend.com/emails',{method:'POST',headers:{Authorization:'Bearer '+resend,'Content-Type':'application/json','Idempotency-Key':'ctfly-receipt-'+receiptId},body:JSON.stringify({from,to:[job.email],subject,html,text,attachments:[{filename:'ctfly-logo.jpg',content:logoBase64,content_type:'image/jpeg',content_id:logoCid},...(pdf?[{filename:'CTFLY-'+receiptId+'.pdf',content:Buffer.from(pdf).toString('base64')}]:[])]}),signal:AbortSignal.timeout(15000)});
    if(!res.ok){sending=false;throw Error('Mail provider rejected the request');}providerId=(await res.json()).id;
   }else{
    const port=Number(env('SMTP_PORT')||'465');
    const transport=nodemailer.createTransport({host:env('SMTP_HOST')||'smtp.gmail.com',port,secure:port===465,requireTLS:port!==465,auth:{user:smtpUser,pass:smtpPassword},connectionTimeout:10000,greetingTimeout:10000,socketTimeout:15000,disableFileAccess:true,disableUrlAccess:true});
    try{
     // Verify the connection before sending so configuration failures remain safe to retry.
     await transport.verify();sending=true;
     const result=await transport.sendMail({from:'CTFLY Gaming Cafe <'+smtpUser+'>',to:job.email,subject,html,text,messageId:'<ctfly-'+receiptId+'@'+smtpUser.split('@')[1]+'>',attachments:[{filename:'ctfly-logo.jpg',content:Buffer.from(logoBase64,'base64'),contentType:'image/jpeg',cid:logoCid,contentDisposition:'inline'},...(pdf?[{filename:'CTFLY-'+receiptId+'.pdf',content:Buffer.from(pdf),contentType:'application/pdf'}]:[])]});
     if(!result.accepted?.length)throw Error('Recipient rejected');providerId=result.messageId;
    }finally{transport.close();}
   }
   await worker('result',{id:receiptId,status:'Sent',provider_id:providerId});processed++;
  }catch{
   await worker('result',{id:billKey(job.bill),status:sending?'Unknown':'Failed',error:sending?'Delivery was interrupted. Verify delivery before retrying.':'Receipt PDF, mail configuration or recipient could not be verified.'});
  }
 }
 return {configured:true,processed};
}
function mailReady(){const smtpUser=env('SMTP_USER'),smtpPassword=env('SMTP_APP_PASSWORD').replace(/\s/g,''),resend=env('RESEND_API_KEY'),from=env('RECEIPT_FROM');return Boolean(resend&&from)||Boolean(smtpUser&&smtpPassword);}
async function sendMessage(to:string,subject:string,html:string,text:string){
 const smtpUser=env('SMTP_USER'),smtpPassword=env('SMTP_APP_PASSWORD').replace(/\s/g,''),resend=env('RESEND_API_KEY'),from=env('RECEIPT_FROM');
 if(resend&&from){
  const res=await fetch('https://api.resend.com/emails',{method:'POST',headers:{Authorization:'Bearer '+resend,'Content-Type':'application/json'},body:JSON.stringify({from,to:[to],subject,html,text}),signal:AbortSignal.timeout(12000)});
  if(!res.ok)throw Error('Mail provider rejected the request');
  return;
 }
 const port=Number(env('SMTP_PORT')||'465');
 const transport=nodemailer.createTransport({host:env('SMTP_HOST')||'smtp.gmail.com',port,secure:port===465,requireTLS:port!==465,auth:{user:smtpUser,pass:smtpPassword},connectionTimeout:8000,greetingTimeout:8000,socketTimeout:12000,disableFileAccess:true,disableUrlAccess:true});
 try{
  await transport.verify();
  const result=await transport.sendMail({from:'CTFLY Gaming Cafe <'+smtpUser+'>',to,subject,html,text});
  if(!result.accepted?.length)throw Error('Recipient rejected');
 }finally{transport.close();}
}
function signupHtml(code:string){
 return '<div style="background:#0b1013;color:#f4f7f8;font-family:Arial,sans-serif;padding:32px;border-radius:20px"><h2 style="color:#c6f56b">CTFLY · Join the club</h2><p>Enter this code in CTFLY to confirm your email address:</p><p style="font-size:32px;font-weight:bold;letter-spacing:8px">'+code+'</p><p>This code expires in 15 minutes and can only be used once. If you did not request it, you can ignore this email.</p></div>';
}
function recoveryHtml(code:string){
 return '<div style="background:#0b1013;color:#f4f7f8;font-family:Arial,sans-serif;padding:32px;border-radius:20px"><h2 style="color:#c6f56b">CTFLY · Get back in the game</h2><p>Enter this recovery code in CTFLY, then choose a new password:</p><p style="font-size:32px;font-weight:bold;letter-spacing:8px">'+code+'</p><p>This code expires in 15 minutes and can only be used once. If you did not request a password reset, ignore this email.</p></div>';
}
function signupAccountError(body:{password?:unknown;name?:unknown;phone?:unknown}){
 const password=String(body.password??'');
 const name=String(body.name??'').trim();
 const phone=String(body.phone??'').trim();
 if(name.length<2||name.length>80)return 'Enter your name.';
 if(!phone)return 'Enter your phone number.';
 if(!/^[0-9]{10,11}$/.test(phone))return 'Enter a phone number of 10 or 11 digits.';
 if(password.length<8||!/[A-Z]/.test(password)||!/[a-z]/.test(password)||!/[^A-Za-z0-9\s]/.test(password))
  return 'Password must be at least 8 characters and include uppercase, lowercase, and a special character.';
 return '';
}
async function signupMail(body:{email?:unknown;password?:unknown;name?:unknown;dob?:unknown;phone?:unknown}){
 const email=String(body.email??'').trim().toLowerCase();
 if(!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))return json({message:'Enter a valid email address.'},400);
 const accountError=signupAccountError(body);
 if(accountError)return json({message:accountError},400);
 if(!mailReady())return json({message:'Email delivery is not configured.'},503);
 let issued:{status?:string;code?:string};
 try{
  await rpc('ctfly_signup',{
   p_email:email,
   p_password:String(body.password??''),
   p_name:String(body.name??'').trim(),
   p_dob:String(body.dob??''),
   p_phone:String(body.phone??'').trim(),
  },admin);
  issued=await rpc('ctfly_issue_signup',{p_email:email},admin) as {status?:string;code?:string};
 }catch(e){
  return json({message:e instanceof Error?e.message:'Unable to create account.'},400);
 }
 const code=String(issued.code??'');
 if(issued.status!=='issued'||!/^\d{6}$/.test(code))return json({message:'The verification email could not be sent. Try again.'},502);
 const subject='CTFLY · Confirm your email';
 const text='Your CTFLY verification code is '+code+'. Enter it in CTFLY to confirm your email address. It expires in 15 minutes.';
 try{await sendMessage(email,subject,signupHtml(code),text);}catch{return json({message:'The verification email could not be sent. Try again.'},502);}
 return json({message:'Check your email for your verification code.'});
}
async function resendSignupMail(body:{email?:unknown}){
 const email=String(body.email??'').trim().toLowerCase();
 if(!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))return json({message:'Enter a valid email address.'},400);
 if(!mailReady())return json({message:'Email delivery is not configured.'},503);
 const issued=await rpc('ctfly_issue_signup_resend',{p_email:email},admin) as {status?:string;code?:string};
 if(issued.status!=='issued')return json({message:'If an unconfirmed account exists, a new verification code has been sent.'});
 const code=String(issued.code??'');
 if(!/^\d{6}$/.test(code))return json({message:'The verification email could not be sent. Try again.'},502);
 const subject='CTFLY · Confirm your email';
 const text='Your CTFLY verification code is '+code+'. Enter it in CTFLY to confirm your email address. It expires in 15 minutes.';
 try{await sendMessage(email,subject,signupHtml(code),text);}catch{return json({message:'The verification email could not be sent. Try again.'},502);}
 return json({message:'If an unconfirmed account exists, a new verification code has been sent.'});
}
async function recoveryMail(body:{email?:unknown}){
 const email=String(body.email??'').trim().toLowerCase();
 if(!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))return json({message:'Enter a valid email address.'},400);
 if(!mailReady())return json({message:'Email delivery is not configured.'},503);
 const issued=await rpc('ctfly_issue_recovery',{p_email:email},admin) as {status?:string;code?:string};
 if(issued.status!=='issued')return json({message:'If an account exists, a recovery code has been sent to that email.'});
 const code=String(issued.code??'');
 if(!/^\d{6}$/.test(code))return json({message:'The recovery email could not be sent. Try again.'},502);
 const subject='Your CTFLY recovery code';
 const text='Your CTFLY recovery code is '+code+'. It expires in 15 minutes. If you did not ask to reset your password, you can ignore this email.';
 try{await sendMessage(email,subject,recoveryHtml(code),text);}catch{return json({message:'The recovery email could not be sent. Try again.'},502);}
 return json({message:'If an account exists, a recovery code has been sent to that email.'});
}
Deno.serve(async req=>{
 if(req.method!=='POST')return json({message:'POST required'},405);
 try{
  const secret=req.headers.get('X-Receipt-Worker');
  if(secret){try{return json(await dispatch(secret));}catch(e){console.error('Receipt worker unavailable:',e instanceof Error?e.message:'Service failure');return json({message:'Worker authentication or service failed'},403);}}
  if(Number(req.headers.get('Content-Length')||0)>6000000)return json({message:'Image exceeds 4 MB'},413);
  const body=await req.json();
  if(body.operation==='recovery')return await recoveryMail(body);
  if(body.operation==='signup')return await signupMail(body);
  if(body.operation==='resend_signup')return await resendSignupMail(body);
  const session=req.headers.get('X-CTFLY-Session')??'';if(!session)return json({message:'Sign in required'},401);
  let user:{id?:string};
  try{user=await rpc('ctfly_session_profile',{},anon,session);}catch{return json({message:'Sign in required'},401);}
  if(!user.id)return json({message:'Sign in required'},401);
  const buckets:Record<string,string>={poster:'event-posters',product:'product-images'};
  const bucket=buckets[body.operation];
  if(!bucket)return json({message:'Unsupported operation'},400);
  const snapshot=await rpc('ctfly_snapshot',{},anon,session);
  if(!['staff','admin'].includes(snapshot.profile?.role)||!snapshot.profile?.active)return json({message:'Staff access required'},403);
  if(typeof body.base64!=='string'||body.base64.length>5592408)return json({message:'Image must be a JPEG under 4 MB'},400);
  const bytes=Buffer.from(body.base64,'base64');if(bytes.length>4194304||bytes.length<4||bytes[0]!==255||bytes[1]!==216||bytes[2]!==255)return json({message:'Choose a valid JPEG image'},400);
  const path=user.id+'/'+crypto.randomUUID()+'.jpg';const uploaded=await fetch(url+'/storage/v1/object/'+bucket+'/'+path,{method:'POST',headers:{apikey:admin,...(admin.startsWith('eyJ')?{Authorization:'Bearer '+admin}:{}),'Content-Type':'image/jpeg','x-upsert':'false'},body:bytes,signal:AbortSignal.timeout(15000)});
  if(!uploaded.ok)return json({message:'Image could not be uploaded. Try again.'},502);
  return json({url:url+'/storage/v1/object/public/'+bucket+'/'+path});
 }catch{return json({message:'Service could not complete the request. Try again.'},500);}
});
