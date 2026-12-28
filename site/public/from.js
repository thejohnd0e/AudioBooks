// The site the visitor came from goes along with the download (lib/stats.js): its name only, never the page's address.
// It is remembered until the tab is closed, for who first walks around the pages. A link may name itself: /?site=4pda.to
(function(){
 var site='';
 try{
  var named=/[?&]site=([\w.-]+)/.exec(location.search),host=document.referrer?new URL(document.referrer).hostname:'';
  site=named?named[1]:host!==location.hostname?host:'';
  if(site)sessionStorage.setItem('site',site);else site=sessionStorage.getItem('site')||'';
 }catch(e){}
 if(site)document.querySelectorAll('a[href^="/download"]').forEach(function(a){a.href+='&site='+encodeURIComponent(site)});
})();
